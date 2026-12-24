package com.open4id.example.android;

import android.app.Activity;
import android.os.Bundle;
import android.text.method.ScrollingMovementMethod;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.open4id.sdk.Open4IDAuthClient;
import com.open4id.sdk.Open4IDPlayBillingStore;
import com.open4id.sdk.PaymentTypes;
import com.open4id.sdk.bridge.BridgeConfig;
import com.open4id.sdk.bridge.BridgeEvent;
import com.open4id.sdk.bridge.Open4IDAuthBridge;

import java.util.List;
import java.util.Map;

/**
 * Smallest published-SDK integration through the optional
 * {@link Open4IDAuthBridge}: editable publisher fields, bootstrap, register,
 * password sign-in, guest, the built-in login dialog, refresh, sign out, and
 * Play Billing payments. The bridge owns client configuration/lifecycle,
 * built-in Play Billing store creation before bootstrap, main-thread delivery,
 * and semantic events ({@code auth.*}, {@code payment.result},
 * {@code entitlements.changed}); no framework and no custom auth view code.
 *
 * <p>The package name plus redirect URI below must be registered for the dev
 * application first (Portal → Applications → Authentication: enable the
 * android platform with this exact package, and register the exact redirect
 * URI) — otherwise bootstrap answers {@code client.bootstrap.invalid}.</p>
 *
 * <p>The payments screen's catalog ({@code payments().products()}), ledger
 * purchases list ({@code payments().purchases()}), and Play price resolution
 * ({@code store.loadProducts()}) are raw surfaces the bridge does not wrap;
 * they use the host-owned client created by the
 * {@link com.open4id.sdk.bridge.AuthClientProvider} passed to the bridge.
 * Purchases and restores themselves run through the bridge.</p>
 */
public class MainActivity extends Activity {
    /** Optional bridge: owns client configuration, store creation, and events. */
    private Open4IDAuthBridge bridge;
    /** Fingerprint of the editable fields the current bridge was built from. */
    private String bridgeFingerprint;
    /** Raw client created by the bridge's provider (for unwrapped surfaces). */
    private Open4IDAuthClient client;
    private EditText appId;
    private EditText environment;
    private EditText publicKey;
    private EditText endpoint;
    private EditText redirectUri;
    private EditText email;
    private EditText password;
    private TextView log;
    private android.view.View mainView;
    // Payments screen state (see openPayments).
    private boolean showingPayments = false;
    private android.window.OnBackInvokedCallback backInvokedCallback;
    /** Renders the payment screen's live entitlement panel while it is open. */
    private Runnable paymentsRender;
    // The SDK's built-in Play Billing store, created by the bridge on attach
    // (this is the same instance: the SDK caches one store per client).
    private Open4IDPlayBillingStore store;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        appId = field(root, "app_4a17c6406abaefdf0d9a705e7175b37c");
        environment = field(root, "development");
        publicKey = field(root, "sdk_pk_1c91d1ee8bcf04e9226c09f291bd18c21ceeaa6f61b34203");
        endpoint = field(root, "https://id.open4id.com/api");
        redirectUri = field(root, "com.open4id.example.android://open4id/callback");
        email = field(root, "player@example.com");
        password = field(root, "");
        password.setHint("password (8+ characters)");

        button(root, "1. Bootstrap", this::onBootstrap);
        button(root, "2a. Register", this::onRegister);
        button(root, "2b. Sign in", this::onSignIn);
        button(root, "2c. Continue as guest", this::onGuest);
        button(root, "2d. Open login dialog", this::onOpenLoginDialog);
        button(root, "3. Refresh session", this::onRefresh);
        button(root, "4. Sign out", this::onSignOut);
        button(root, "5. Payments (Play Billing)", this::openPayments);

        log = new TextView(this);
        log.setMovementMethod(new ScrollingMovementMethod());
        log.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(log);
        root.addView(scroll,
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));

        ScrollView outer = new ScrollView(this);
        outer.addView(root);
        mainView = outer;
        // Target SDK 36 enforces edge-to-edge: without this the top
        // fields render under the status bar. Confine content to the
        // system windows instead.
        outer.setFitsSystemWindows(true);
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            // System Back returns from the payments screen instead of
            // leaving the app (API 33+ routes Back through the dispatcher;
            // the onBackPressed override below covers older releases).
            backInvokedCallback = () -> {
                if (showingPayments) {
                    leavePayments();
                } else {
                    finish();
                }
            };
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    backInvokedCallback);
        }
        setContentView(outer);
        applyLightStatusBar();
        // Attach the bridge with the current fields. attach() builds and
        // configures the client, registers the semantic event sink, and
        // creates the built-in Play Billing store before any bootstrap.
        if (ensureBridge() != null) {
            // App-open analytics: one fire-and-forget cold-start ping per
            // launch feeds the dashboard's opens/devices. The bridge owns
            // the client configuration; trackAppOpen() never blocks.
            bridge.trackAppOpen();
            appendLog("appOpen ping sent (fire-and-forget)");
        } else {
            appendLog("appOpen ping skipped: configuration invalid");
        }
    }

    /**
     * Our backgrounds are light, so the status bar icons must be dark —
     * otherwise the clock/icons vanish into the background.
     * Must run after setContentView (no decor view exists before it).
     */
    private void applyLightStatusBar() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            android.view.WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.setSystemBarsAppearance(
                        android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
                        android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                    android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
    }

    /**
     * Applies the editable fields to the bridge. A started bridge's
     * configuration is immutable, so changing any field releases the old
     * bridge and builds a fresh one; the provider captures the raw client it
     * creates for unwrapped payment surfaces.
     */
    private Open4IDAuthBridge ensureBridge() {
        String fingerprint = text(appId) + "\n" + text(environment) + "\n"
                + text(publicKey) + "\n" + text(endpoint) + "\n"
                + text(redirectUri);
        if (bridge != null && fingerprint.equals(bridgeFingerprint)) {
            return bridge;
        }
        if (bridge != null) {
            bridge.detach();
            bridge.release();
            bridge = null;
            bridgeFingerprint = null;
            client = null;
            store = null;
            appendLog("configuration changed — bridge reset");
        }
        Open4IDAuthBridge created = null;
        try {
            BridgeConfig config = BridgeConfig.builder()
                    .appId(text(appId))
                    .environment(text(environment))
                    .publicSdkKey(text(publicKey))
                    .endpoint(text(endpoint))
                    .redirectUri(text(redirectUri))
                    .packageName(getPackageName())
                    .appName("Open4ID Minimal")
                    .build();
            created = new Open4IDAuthBridge(config,
                    (cfg, activity) -> {
                        Open4IDAuthClient createdClient = new Open4IDAuthClient(activity);
                        client = createdClient;
                        return createdClient;
                    },
                    this::onBridgeEvent,
                    null);
            created.attach(this);
            bridge = created;
            bridgeFingerprint = fingerprint;
            return bridge;
        } catch (RuntimeException e) {
            if (created != null) {
                created.release();
            }
            client = null;
            store = null;
            appendLog("configure: " + e.getMessage());
            return null;
        }
    }

    /** Semantic bridge events → log console, paid-state line, payments UI. */
    private void onBridgeEvent(BridgeEvent event) {
        appendLog("event " + event.name + " " + event.payload);
        if (BridgeEvent.AUTH_STATE_CHANGED.equals(event.name)) {
            if (Boolean.TRUE.equals(event.getBoolean("authenticated"))) {
                appendLog("auth state: signed in sub=" + event.getString("user_id"));
            } else {
                appendLog("auth state: signed out");
            }
        } else if (BridgeEvent.ENTITLEMENTS_CHANGED.equals(event.name)) {
            appendLog(describePaidState(event));
            if (paymentsRender != null) {
                paymentsRender.run();
            }
        }
    }

    private void onBootstrap() {
        Open4IDAuthBridge current = ensureBridge();
        if (current == null) {
            return;
        }
        appendLog("bootstrap…");
        current.bootstrap().whenComplete((bootstrap, error) -> {
            if (error != null) {
                appendLog("bootstrap failed: " + rootMessage(error));
                return;
            }
            String name = bootstrap.displayName != null ? bootstrap.displayName : "(no display_name)";
            appendLog("bootstrap ok: app=" + name);
        });
    }

    private void onRegister() {
        Open4IDAuthBridge current = ensureBridge();
        if (current == null) {
            return;
        }
        appendLog("register…");
        current.register(text(email), text(password)).whenComplete((ignored, error) -> {
            if (error != null) {
                appendLog("register failed: " + rootMessage(error));
                return;
            }
            appendLog("registered. Check the inbox for the 24h verification email, then sign in.");
        });
    }

    private void onSignIn() {
        Open4IDAuthBridge current = ensureBridge();
        if (current == null) {
            return;
        }
        appendLog("sign in…");
        current.signInWithPassword(text(email), text(password)).whenComplete((session, error) -> {
            if (error != null) {
                appendLog("sign in failed: " + rootMessage(error));
                return;
            }
            appendLog("signed in: sub=" + session.userId);
        });
    }

    private void onGuest() {
        Open4IDAuthBridge current = ensureBridge();
        if (current == null) {
            return;
        }
        appendLog("guest sign-in…");
        current.continueAsGuest().whenComplete((session, error) -> {
            if (error != null) {
                appendLog("guest failed: " + rootMessage(error));
                return;
            }
            appendLog("guest ok: sub=" + session.userId);
        });
    }

    private void onOpenLoginDialog() {
        Open4IDAuthBridge current = ensureBridge();
        if (current == null) {
            return;
        }
        appendLog("login dialog…");
        current.openLoginDialog();
    }

    private void onRefresh() {
        Open4IDAuthBridge current = ensureBridge();
        if (current == null) {
            return;
        }
        appendLog("refresh…");
        current.refreshSession().whenComplete((session, error) -> {
            if (error != null) {
                appendLog("refresh failed: " + rootMessage(error));
                return;
            }
            appendLog("refresh ok: sub=" + session.userId);
        });
    }

    private void onSignOut() {
        Open4IDAuthBridge current = ensureBridge();
        if (current == null) {
            return;
        }
        appendLog("sign out…");
        current.signOut().whenComplete((ignored, error) -> {
            if (error != null) {
                appendLog("sign out failed: " + rootMessage(error));
                return;
            }
            appendLog("signed out.");
        });
    }

    /**
     * Payments screen: the SDK's built-in Play Billing store owns the whole
     * purchase lifecycle (sheet → verification → acknowledge/consume after
     * acceptance), so the example only drives it and logs every step.
     * Since the SDK rehydrates paid state once per process after the first
     * bootstrap (a stored session refreshes the ledger; a lost session
     * restores through the store's proof source), the "Restore purchases"
     * button below is mostly a demonstration — opening the screen still
     * calls {@code store.restore()} explicitly so the flow is observable in
     * the log.
     */
    private void openPayments() {
        Open4IDAuthBridge current = ensureBridge();
        if (current == null) {
            return;
        }
        appendLog("payments bootstrap…");
        current.bootstrap().whenComplete((bootstrap, error) -> {
            if (error != null) {
                appendLog("payments bootstrap failed: " + rootMessage(error));
                return;
            }
            runOnUiThread(this::showPayments);
        });
    }

    private void showPayments() {
        if (client == null) {
            appendLog("payments unavailable: bridge not configured");
            return;
        }
        if (store == null) {
            try {
                // The bridge already created and cached this client's one
                // store on attach; this returns the same instance.
                store = client.playBillingPayments(this);
            } catch (RuntimeException e) {
                appendLog("store unavailable: " + rootMessage(e));
                return;
            }
        }
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setPadding(pad, pad, pad, pad);

        PaymentTypes.PaymentCatalog catalog = client.payments().products();
        TextView catalogView = new TextView(this);
        catalogView.setTextSize(13);
        catalogView.setText(describeCatalog(catalog));
        screen.addView(catalogView);

        EditText productId = field(screen, firstPlayProduct(catalog));

        // Resolve the shop with Play prices, then run the startup restore —
        // the first load also connects the built-in billing client.
        store.loadProducts().whenComplete((rows, error) -> {
            if (error != null) {
                appendLog("shop failed: " + rootMessage(error));
                restorePurchases("startup restore (ledger only)", false);
                return;
            }
            for (Open4IDPlayBillingStore.PlayStoreProduct row : rows) {
                appendLog("shop: " + row.product.productId + " [" + row.product.type
                        + "] " + (row.isResolvable()
                                ? row.formattedPrice : "(not in Play — Buy disabled)"));
            }
            restorePurchases("startup restore", false);
        });

        Button buyBtn = new Button(this);
        buyBtn.setText("Buy with Play Billing");
        buyBtn.setOnClickListener(v -> {
            Open4IDAuthBridge current = bridge;
            if (current == null) {
                appendLog("purchase failed: bridge not configured");
                return;
            }
            current.purchaseProduct(text(productId))
                    .whenComplete((outcome, error) -> {
                        if (error != null) {
                            appendLog("purchase failed: " + rootMessage(error));
                            return;
                        }
                        if (outcome.isCancelled()) {
                            appendLog("play purchase cancelled");
                            return;
                        }
                        if (outcome.isPending()) {
                            appendLog("play purchase pending (ask-to-buy): "
                                    + "a later restore picks it up");
                            return;
                        }
                        appendLog("play purchase ok: " + outcome.productId);
                        if (outcome.receiptState != null) {
                            appendLog("consumable " + outcome.receiptState + ": "
                                    + outcome.transactionRef + " x"
                                    + outcome.quantity
                                    + " (refunded " + outcome.refundedQuantity + ")");
                            return;
                        }
                        appendLog("verify ok: " + outcome.entitlements.size()
                                + " entitlement(s)");
                    });
        });
        screen.addView(buyBtn);

        Button restoreBtn = new Button(this);
        restoreBtn.setText("Restore purchases");
        restoreBtn.setOnClickListener(v -> restorePurchases("restore", true));
        screen.addView(restoreBtn);

        // Webhook delivery is not implemented, so refunds are learned by
        // reading the player's ledger receipts. A game grants items keyed
        // by transactionRef and reverses refundedQuantity; the example only
        // logs them because it owns no item balance.
        Button purchasesBtn = new Button(this);
        purchasesBtn.setText("List payment purchases");
        purchasesBtn.setOnClickListener(v -> client.payments().purchases()
                .whenComplete((rows, error) -> {
                    if (error != null) {
                        appendLog("purchases failed: " + rootMessage(error));
                        return;
                    }
                    appendLog("purchases ok: " + rows.size() + " receipt(s)");
                    for (PaymentTypes.PaymentPurchase purchase : rows) {
                        appendLog("  " + purchase.transactionRef + " "
                                + purchase.productId + " [" + purchase.type + "] "
                                + purchase.status + " x" + purchase.quantity
                                + (purchase.refundedQuantity > 0
                                        ? " (refunded " + purchase.refundedQuantity + ")"
                                        : ""));
                    }
                }));
        screen.addView(purchasesBtn);

        Button refreshBtn = new Button(this);
        refreshBtn.setText("Refresh entitlements");
        refreshBtn.setOnClickListener(v -> {
            Open4IDAuthBridge current = bridge;
            if (current == null) {
                appendLog("entitlements failed: bridge not configured");
                return;
            }
            current.refreshEntitlements().whenComplete((rows, error) -> {
                if (error != null) {
                    appendLog("entitlements failed: " + rootMessage(error));
                    return;
                }
                appendLog("entitlements ok: " + rows.size());
            });
        });
        screen.addView(refreshBtn);

        TextView state = new TextView(this);
        state.setTextSize(13);
        state.setTextIsSelectable(true);
        ScrollView stateScroll = new ScrollView(this);
        stateScroll.addView(state);
        screen.addView(stateScroll,
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        0, 1f));

        Runnable render = () -> state.setText(describeEntitlements());
        render.run();
        paymentsRender = render;

        Button back = new Button(this);
        back.setText("Back");
        back.setOnClickListener(v -> leavePayments());
        screen.addView(back,
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));

        showingPayments = true;
        // Same edge-to-edge guard as the main screen above.
        screen.setFitsSystemWindows(true);
        setContentView(screen);
    }

    /**
     * Restores this player's purchases: the ledger recompute plus the store
     * proofs the built-in store collects from Play. A stored session keeps
     * its player and re-submits its purchases; a reinstall starts as a
     * guest and the proof moves an anonymous binding to it. The store
     * finishes restored purchases (consume consumables, acknowledge the
     * rest) only when the server accepted every proof.
     *
     * <p>{@code interactive} is the player-pressed "Restore purchases"
     * path: it connects the Play client explicitly, includes suspended
     * subscriptions in the query, and reports {@code storeSynced}. The
     * startup restore stays passive. Play has no sign-in sheet and no
     * cancellable step, so there is no cancellation case here (unlike iOS).</p>
     */
    private void restorePurchases(String label, boolean interactive) {
        Open4IDAuthBridge current = bridge;
        if (current == null) {
            appendLog(label + " failed: bridge not configured");
            return;
        }
        appendLog(label + ": " + (interactive ? "interactive restore…" : "restore…"));
        current.restorePurchases(interactive)
                .whenComplete((result, error) -> {
                    if (error != null) {
                        appendLog(label + " failed: " + rootMessage(error));
                        return;
                    }
                    appendLog(label + " ok: " + result.entitlements.size()
                            + " entitlement(s), verified=" + result.verified
                            + " rejected=" + result.rejected
                            + " conflict=" + result.conflict
                            + ", storeSynced=" + result.storeSynced
                            + (result.proofsUnavailable
                                    ? ", store proofs unavailable" : ""));
                    if (result.conflict > 0) {
                        appendLog(label + ": purchase owned by another account — "
                                + "sign in as that account to recover it");
                    }
                });
    }

    private void leavePayments() {
        showingPayments = false;
        paymentsRender = null;
        setContentView(mainView);
    }

    private static String firstPlayProduct(PaymentTypes.PaymentCatalog catalog) {
        for (PaymentTypes.PaymentProduct product : catalog.forPlatform("google_play")) {
            return product.productId;
        }
        return "sku_premium";
    }

    private static String describeCatalog(PaymentTypes.PaymentCatalog catalog) {
        if (!catalog.enabled) {
            return "payments: disabled (no store enabled or no catalog)";
        }
        StringBuilder out = new StringBuilder("payments: enabled, ")
                .append(catalog.products.size()).append(" product(s)\n");
        for (PaymentTypes.PaymentProduct product : catalog.forPlatform("google_play")) {
            out.append("  ").append(product.productId)
                    .append(" [").append(product.type).append("] -> ")
                    .append(product.isConsumable()
                            ? "(consumable, no entitlement)" : product.entitlements)
                    .append('\n');
        }
        return out.toString();
    }

    private String describeEntitlements() {
        PaymentTypes.EntitlementSnapshot snapshot =
                client != null ? client.entitlements().current() : null;
        if (snapshot == null) {
            return "entitlements: none fetched yet (sign in, then buy or restore)";
        }
        StringBuilder out = new StringBuilder("entitlements fetchedAt=")
                .append(snapshot.fetchedAtMillis).append('\n');
        for (PaymentTypes.Entitlement entitlement : snapshot.entitlements) {
            out.append("  ").append(entitlement.key)
                    .append(" = ").append(entitlement.state)
                    .append(" via ").append(entitlement.source);
            if (entitlement.expiresAt != null) {
                out.append(" until ").append(entitlement.expiresAt);
            }
            out.append('\n');
        }
        return out.toString();
    }

    /**
     * One-line paid-state summary from the bridge's {@code entitlements.changed}
     * payload: a cleared snapshot means "signed out / not fetched yet" — never
     * "not purchased".
     */
    private static String describePaidState(BridgeEvent event) {
        if (!Boolean.TRUE.equals(event.getBoolean("authenticated"))) {
            return "paid state: entitlements cleared (signed out)";
        }
        Object rawRows = event.get("rows");
        if (!(rawRows instanceof List) || ((List<?>) rawRows).isEmpty()) {
            return "paid state: no entitlements (nothing purchased)";
        }
        StringBuilder out = new StringBuilder("paid state:");
        for (Object row : (List<?>) rawRows) {
            if (!(row instanceof Map)) {
                continue;
            }
            Map<?, ?> values = (Map<?, ?>) row;
            out.append(' ').append(values.get("key"))
                    .append(" = ").append(values.get("state")).append(';');
        }
        return out.toString();
    }

    private EditText field(LinearLayout root, String initial) {
        EditText edit = new EditText(this);
        edit.setText(initial);
        edit.setSingleLine(true);
        edit.setTextSize(13);
        root.addView(edit,
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
        return edit;
    }

    private void button(LinearLayout root, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(v -> action.run());
        root.addView(button,
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void appendLog(String line) {
        runOnUiThread(() -> log.append(line + "\n"));
    }

    private static String text(EditText edit) {
        return edit.getText().toString().trim();
    }

    private static String rootMessage(Throwable error) {
        Throwable cause = error.getCause() != null ? error.getCause() : error;
        return String.valueOf(cause.getMessage());
    }

    @Override
    protected void onDestroy() {
        if (backInvokedCallback != null
                && android.os.Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(backInvokedCallback);
        }
        paymentsRender = null;
        if (bridge != null) {
            bridge.detach();
            bridge.release();
            bridge = null;
        }
        store = null;
        client = null;
        super.onDestroy();
    }

    /**
     * System Back returns from the payments screen to the main panel
     * instead of leaving the app (pre-API-33 path; the registered
     * back-invoked callback covers newer releases).
     */
    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (showingPayments) {
            leavePayments();
            return;
        }
        super.onBackPressed();
    }
}
