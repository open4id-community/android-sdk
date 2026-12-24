package com.open4id.example.android;

import android.app.Activity;
import android.os.Bundle;
import android.text.method.ScrollingMovementMethod;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.open4id.ads.bridge.Open4IDAdsBridge;
import com.open4id.sdk.Open4IDAuthClient;
import com.open4id.sdk.Open4IDPlayBillingStore;
import com.open4id.sdk.PaymentTypes;

import java.util.Map;

/**
 * Ads variant of the minimal published-SDK integration (see
 * {@code android-sdk-minimal}): the same headless {@link Open4IDAuthClient}
 * flows plus the Open4ID ads bridge — configuration (standalone bootstrap of
 * the {@code ads} block), UMP-gated mobile-ads initialization, default and
 * centered 320dp banners, banner removal, interstitial, and rewarded. The
 * bridge owns Activity wiring, the pending-action queue, and semantic events.
 *
 * <p>The package name plus redirect URI below must be registered for the dev
 * application first (Portal → Applications → Authentication: enable the
 * android platform with this exact package, and register the exact redirect
 * URI) — otherwise bootstrap answers {@code client.bootstrap.invalid}. The
 * AdMob unit ids come from the Portal's Ads tab; this example's manifest
 * carries Google's test application id so the sample never serves real ads.</p>
 */
public class MainActivity extends Activity {
    private final Open4IDAuthClient client = new Open4IDAuthClient();
    private EditText appId;
    private EditText environment;
    private EditText publicKey;
    private EditText endpoint;
    private EditText redirectUri;
    private EditText email;
    private EditText password;
    private TextView log;
    private android.view.View mainView;
    // Listens to auth state changes from any source (sign-in, sign-out,
    // refresh, deletion).
    private Runnable authStateListener;
    // Payments screen state (see openPayments).
    private boolean showingPayments = false;
    private android.window.OnBackInvokedCallback backInvokedCallback;
    /** Detaches the payment screen's entitlement listener on exit. */
    private Runnable paymentsUnsubscribe;
    /** Logs paid-state changes on the main screen (launch restore, purchases,
     *  sign-in/out). App-lifetime like {@link #authStateListener}. */
    private Runnable entitlementsListener;
    // The SDK's built-in Play Billing store (created on first open); the
    // SDK owns the sheet, verification, and the acknowledge lifecycle.
    private Open4IDPlayBillingStore store;
    // Ads screen + bridge state: the ads bridge performs its own standalone
    // bootstrap, so it works even when this host never bootstraps the core
    // SDK. It owns initialization ordering, the pending queue, and events.
    private boolean showingAds = false;
    private Open4IDAdsBridge adsBridge;
    private FrameLayout adsBannerRoot;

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
        button(root, "3. Refresh session", this::onRefresh);
        button(root, "4. Sign out", this::onSignOut);
        button(root, "5. Payments (Play Billing)", this::openPayments);
        button(root, "6. Ads: configure + initialize", this::onAdsInitialize);
        button(root, "7a. Ads: banner", this::onAdsBanner);
        button(root, "7b. Ads: centered banner (320dp)", this::onAdsCenteredBanner);
        button(root, "7c. Ads: hide banner", this::onAdsHideBanner);
        button(root, "8. Ads: interstitial", this::onAdsInterstitial);
        button(root, "9. Ads: rewarded", this::onAdsRewarded);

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
                } else if (showingAds) {
                    leaveAds();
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
        // Listen to auth state changes from any source so the main app
        // can react (e.g. show game lobby when signed in).
        authStateListener = client.onAuthStateChanged((session, user) -> {
            if (session != null) {
                appendLog("auth state: signed in sub=" + session.userId);
            } else {
                appendLog("auth state: signed out");
            }
        });
        // The SDK's launch restore fills paid state once per process after
        // the first bootstrap (a stored session refreshes the ledger; a
        // lost session signs in as a guest and restores through the store's
        // proof source). Log the change so the automatic behavior is
        // visible on the main screen without opening the payments screen.
        entitlementsListener = client.entitlements().onChanged(snapshot ->
                runOnUiThread(() -> appendLog(describePaidState(snapshot))));
        // App-open analytics: one fire-and-forget cold-start ping per
        // launch feeds the dashboard's opens/devices (the same automatic
        // tracking the full sample smoke-tests). It never fails and never
        // blocks — an uninitialized client and every error resolve
        // normally — so the startup path stays untouched. Configure first:
        // the ping is authorized by the public SDK key exactly like
        // bootstrap, and configure() also replays buffered publisher
        // events from a previous process.
        try {
            configureClient();
            client.appOpen();
            appendLog("appOpen ping sent (fire-and-forget)");
        } catch (RuntimeException e) {
            appendLog("appOpen ping skipped: " + e.getMessage());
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

    private void configureClient() {
        client.configure(text(appId), text(environment), text(publicKey),
                text(endpoint), text(redirectUri), null,
                getPackageName());
    }

    private void onBootstrap() {
        try {
            configureClient();
        } catch (RuntimeException e) {
            appendLog("configure: " + e.getMessage());
            return;
        }
        appendLog("bootstrap…");
        client.bootstrap().whenComplete((bootstrap, error) -> {
            if (error != null) {
                appendLog("bootstrap failed: " + rootMessage(error));
                return;
            }
            String name = bootstrap.displayName != null ? bootstrap.displayName : "(no display_name)";
            appendLog("bootstrap ok: app=" + name);
        });
    }

    private void onRegister() {
        try {
            configureClient();
        } catch (RuntimeException e) {
            appendLog("configure: " + e.getMessage());
            return;
        }
        appendLog("register…");
        client.register(text(email), text(password)).whenComplete((ignored, error) -> {
            if (error != null) {
                appendLog("register failed: " + rootMessage(error));
                return;
            }
            appendLog("registered. Check the inbox for the 24h verification email, then sign in.");
        });
    }

    private void onSignIn() {
        try {
            configureClient();
        } catch (RuntimeException e) {
            appendLog("configure: " + e.getMessage());
            return;
        }
        appendLog("sign in…");
        client.signInWithPassword(text(email), text(password)).whenComplete((session, error) -> {
            if (error != null) {
                appendLog("sign in failed: " + rootMessage(error));
                return;
            }
            appendLog("signed in: sub=" + session.userId);
        });
    }

    private void onGuest() {
        try {
            configureClient();
        } catch (RuntimeException e) {
            appendLog("configure: " + e.getMessage());
            return;
        }
        appendLog("guest sign-in…");
        client.continueAsGuest().whenComplete((session, error) -> {
            if (error != null) {
                appendLog("guest failed: " + rootMessage(error));
                return;
            }
            appendLog("guest ok: sub=" + session.userId);
        });
    }

    private void onRefresh() {
        appendLog("refresh…");
        client.refresh().whenComplete((session, error) -> {
            if (error != null) {
                appendLog("refresh failed: " + rootMessage(error));
                return;
            }
            appendLog("refresh ok: sub=" + session.userId);
        });
    }

    private void onSignOut() {
        appendLog("sign out…");
        client.signOut().whenComplete((ignored, error) -> {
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
        try {
            configureClient();
        } catch (RuntimeException e) {
            appendLog("configure: " + e.getMessage());
            return;
        }
        if (store == null) {
            // One call per client: creates the store and registers its
            // proof source, so restore() is self-sufficient.
            store = client.playBillingPayments(this);
        }
        appendLog("payments bootstrap…");
        client.bootstrap().whenComplete((bootstrap, error) -> {
            if (error != null) {
                appendLog("payments bootstrap failed: " + rootMessage(error));
                return;
            }
            runOnUiThread(this::showPayments);
        });
    }

    private void showPayments() {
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
        buyBtn.setOnClickListener(v -> store.purchase(text(productId))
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
                    if (outcome.receipt != null) {
                        appendLog("consumable " + outcome.receipt.state + ": "
                                + outcome.receipt.transactionRef + " x"
                                + outcome.receipt.quantity
                                + " (refunded " + outcome.receipt.refundedQuantity + ")");
                        return;
                    }
                    appendLog("verify ok: " + outcome.entitlements.size()
                            + " entitlement(s)");
                }));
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
        refreshBtn.setOnClickListener(v -> client.entitlements().refresh()
                .whenComplete((snapshot, error) -> {
                    if (error != null) {
                        appendLog("entitlements failed: " + rootMessage(error));
                        return;
                    }
                    appendLog("entitlements ok: " + snapshot.entitlements.size());
                }));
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
        paymentsUnsubscribe = client.entitlements().onChanged(
                snapshot -> runOnUiThread(render));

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
        appendLog(label + ": " + (interactive ? "interactive restore…" : "restore…"));
        (interactive ? store.restoreInteractive() : store.restore())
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
        if (paymentsUnsubscribe != null) {
            paymentsUnsubscribe.run();
            paymentsUnsubscribe = null;
        }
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
        PaymentTypes.EntitlementSnapshot snapshot = client.entitlements().current();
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
     * One-line paid-state summary for the log: a {@code null} snapshot means
     * "unknown / cleared" (signed out or not fetched yet) — never "not
     * purchased".
     */
    private String describePaidState(PaymentTypes.EntitlementSnapshot snapshot) {
        if (snapshot == null) {
            return "paid state: entitlements cleared (signed out)";
        }
        if (snapshot.entitlements.isEmpty()) {
            return "paid state: no entitlements (nothing purchased)";
        }
        StringBuilder out = new StringBuilder("paid state:");
        for (PaymentTypes.Entitlement entitlement : snapshot.entitlements) {
            out.append(' ').append(entitlement.key)
                    .append(" = ").append(entitlement.state).append(';');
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
        if (authStateListener != null) {
            authStateListener.run();
        }
        if (paymentsUnsubscribe != null) {
            paymentsUnsubscribe.run();
            paymentsUnsubscribe = null;
        }
        if (entitlementsListener != null) {
            entitlementsListener.run();
            entitlementsListener = null;
        }
        if (store != null) {
            store.end();
            store = null;
        }
        if (adsBridge != null) {
            adsBridge.detach(this);
            adsBridge.release();
            adsBridge = null;
        }
        adsBannerRoot = null;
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
        if (showingAds) {
            leaveAds();
            return;
        }
        super.onBackPressed();
    }

    // ------------------------------------------------------------------
    // Ads (Open4IDAdsBridge)
    // ------------------------------------------------------------------

    /**
     * Builds a fresh bridge from the current fields and starts the standalone
     * configure → UMP-gated initialize chain. {@code Config.standalone} fetches
     * the ads block off the main thread; the bridge queues actions requested
     * before initialization and emits semantic events on the main thread.
     */
    private void onAdsInitialize() {
        if (adsBridge != null) {
            adsBridge.detach(this);
            adsBridge.release();
            adsBridge = null;
        }
        appendLog("ads: configure (bootstrap)…");
        Open4IDAdsBridge bridge = new Open4IDAdsBridge(new Open4IDAdsBridge.Dependencies()
                .config(Open4IDAdsBridge.Config.standalone(
                        text(endpoint), text(appId), text(environment),
                        text(publicKey), getPackageName()))
                .listener(this::onAdsEvent)
                .rootViewProvider(() -> adsBannerRoot));
        adsBridge = bridge;
        bridge.attach(this);
        bridge.initializeAds();
    }

    /** Semantic ads events → shared log console. Runs on the main thread. */
    private void onAdsEvent(Open4IDAdsBridge.AdsEvent event) {
        appendLog("event " + event.name + " " + event.payload);
        Map<String, Object> payload = event.payload;
        switch (event.name) {
            case Open4IDAdsBridge.EVENT_INITIALIZED:
                appendLog("ads: Google Mobile Ads initialized (test devices: "
                        + payload.get(Open4IDAdsBridge.PAYLOAD_TEST_DEVICE_COUNT) + ")");
                break;
            case Open4IDAdsBridge.EVENT_ERROR:
                appendLog("ads: " + payload.get(Open4IDAdsBridge.PAYLOAD_CODE)
                        + " — " + payload.get(Open4IDAdsBridge.PAYLOAD_MESSAGE));
                break;
            case Open4IDAdsBridge.EVENT_REWARD_EARNED:
                appendLog("ads: REWARD earned type="
                        + payload.get(Open4IDAdsBridge.PAYLOAD_FORMAT)
                        + " amount=" + payload.get(Open4IDAdsBridge.PAYLOAD_AMOUNT));
                break;
            case Open4IDAdsBridge.EVENT_DISMISSED:
                appendLog("ads: " + payload.get(Open4IDAdsBridge.PAYLOAD_FORMAT)
                        + " dismissed");
                break;
            case Open4IDAdsBridge.EVENT_CONSENT_CHANGED:
                appendLog("ads: consent status=" + payload.get(Open4IDAdsBridge.PAYLOAD_STATUS)
                        + " canRequestAds=" + payload.get(Open4IDAdsBridge.PAYLOAD_CAN_REQUEST_ADS)
                        + " privacyOptionsRequired="
                        + payload.get(Open4IDAdsBridge.PAYLOAD_PRIVACY_OPTIONS_REQUIRED));
                break;
            default:
                break;
        }
    }

    private void onAdsBanner() {
        showBannerScreen(null);
    }

    private void onAdsCenteredBanner() {
        showBannerScreen(320);
    }

    private void onAdsHideBanner() {
        if (adsBridge == null) {
            appendLog("ads: no bridge — configure + initialize first");
            return;
        }
        adsBridge.hideBanner();
        appendLog("ads: banner hidden");
    }

    /**
     * Opens the minimal ads screen (a full-screen FrameLayout so the bridge
     * can anchor the banner top/bottom and center a capped-width banner) and
     * requests the banner after layout so the root width is known. A null
     * maxWidth keeps the default adaptive full-width layout; 320 requests the
     * compact centered banner.
     */
    private void showBannerScreen(Integer maxWidthDp) {
        if (adsGuard()) {
            return;
        }
        FrameLayout screen = buildAdsScreen();
        setContentView(screen);
        showingAds = true;
        applyLightStatusBar();
        screen.post(() -> {
            if (adsBridge == null) {
                return;
            }
            if (maxWidthDp == null) {
                adsBridge.showBanner(Open4IDAdsBridge.POSITION_BOTTOM);
                appendLog("ads: banner requested (default full-width adaptive)");
            } else {
                adsBridge.showBanner(Open4IDAdsBridge.POSITION_BOTTOM, maxWidthDp);
                appendLog("ads: centered banner requested (maxWidth=" + maxWidthDp + "dp)");
            }
        });
    }

    private void onAdsInterstitial() {
        if (adsGuard()) {
            return;
        }
        appendLog("ads: interstitial requested");
        adsBridge.showInterstitial();
    }

    private void onAdsRewarded() {
        if (adsGuard()) {
            return;
        }
        appendLog("ads: rewarded requested");
        adsBridge.showRewarded();
    }

    /** Entry points require configure + initialize first; typed bridge errors
     * surface through the listener and this guard keeps the log readable. */
    private boolean adsGuard() {
        if (adsBridge == null || !adsBridge.isInitialized()) {
            appendLog("ads: run button 6 (configure + initialize) first");
            return true;
        }
        return false;
    }

    /** Minimal ads screen: a Back button, a hint, and a full-screen
     * FrameLayout root the bridge adds/removes banners in. */
    private FrameLayout buildAdsScreen() {
        FrameLayout root = new FrameLayout(this);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        panel.setPadding(pad, pad, pad, pad);
        Button back = new Button(this);
        back.setText("← Back");
        back.setOnClickListener(v -> leaveAds());
        panel.addView(back, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView hint = new TextView(this);
        hint.setText("Banner root (Portal-configured unit id; Google test app id"
                + " in the manifest so the sample never serves real ads)");
        panel.addView(hint);
        root.addView(panel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        adsBannerRoot = root;
        return root;
    }

    private void leaveAds() {
        showingAds = false;
        if (adsBridge != null) {
            adsBridge.hideBanner();
        }
        adsBannerRoot = null;
        setContentView(mainView);
        applyLightStatusBar();
        appendLog("ads: back to main panel");
    }
}
