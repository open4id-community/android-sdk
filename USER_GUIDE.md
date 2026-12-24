# Open4ID Android SDK — User Guide

The Open4ID Android SDK provides a Java client and optional login UI for
player authentication, account management, Play Billing, and entitlements.
This guide covers integration in an Android app. For complete method signatures
and advanced examples, see the [Android SDK reference](README.md) and the
[minimal examples](../../examples/README.md).

## Contents

1. [Requirements and installation](#requirements-and-installation)
2. [Publisher and Android setup](#publisher-and-android-setup)
3. [Configure and start](#configure-and-start)
4. [Sign-in and account management](#sign-in-and-account-management)
5. [Built-in login UI](#built-in-login-ui)
6. [Social sign-in](#social-sign-in)
7. [Sessions and events](#sessions-and-events)
8. [Payments and entitlements](#payments-and-entitlements)
9. [Tracking and server callbacks](#tracking-and-server-callbacks)
10. [Errors, security, and troubleshooting](#errors-security-and-troubleshooting)
11. [The optional auth bridge](#the-optional-auth-bridge)

## Requirements and installation

- Android 8.0 (minSdk 26), compileSdk 36, and Java 11 or later.
- Maven Central and Google repositories.
- An Open4ID application, public SDK key, and an enabled Android platform.
- Google Play services and a Play account for Play Billing and Google sign-in.

Add the published SDK to your app's Gradle dependencies:

```gradle
dependencies {
    implementation 'com.open4id:open4id-sdk:1.2.0'
}
```

The SDK includes the Play Billing dependency. Declare the billing permission
when selling products:

```xml
<uses-permission android:name="com.android.vending.BILLING" />
```

Network operations return `CompletableFuture`s. Do not block the Android
main thread with `.get()`; chain callbacks and dispatch UI updates to the main
thread. Code below assumes an `Activity` and its `runOnUiThread` method.

## Publisher and Android setup

In the Publisher Portal, enable Android for the appropriate application and
environment, and set the exact application package name. Enable the desired
login methods and issue a public `sdk_pk_...` key for Android. Never embed an
`sdk_sk_...` key or provider secret.

A native callback can use `com.example.game://open4id/callback`; on Android
the scheme must match the registered package name. Native custom schemes do
not need to be added to the Portal's **web** redirect list. Web HTTPS
redirects, by contrast, must be registered exactly. For social callbacks,
declare the scheme and the provider callback paths in your manifest:

```xml
<activity android:name=".MainActivity" android:exported="true"
    android:launchMode="singleTask">
    <intent-filter>
        <action android:name="android.intent.action.VIEW" />
        <category android:name="android.intent.category.DEFAULT" />
        <category android:name="android.intent.category.BROWSABLE" />
        <data android:scheme="com.example.game"
              android:host="open4id" android:pathPrefix="/" />
    </intent-filter>
</activity>
```

Forward incoming social callback intents to the same client:

```java
@Override protected void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    setIntent(intent);
    if (intent.getData() != null) {
        client.completeDeepLink(intent.getData());
    }
}
```

Also handle a callback delivered in the initial activity intent when relevant.
For a complete host implementation, see
[`android-sdk-minimal-ui`](../../examples/android-sdk-minimal-ui).

## Configure and start

Keep a client for your app's lifetime. Use the actual package name, public
key and app ID from your own configuration:

```java
import com.open4id.sdk.Open4IDAuthClient;

Open4IDAuthClient client = new Open4IDAuthClient(this);
client.configure(
    "app_0123456789abcdef",
    "development",                     // development, sandbox, or production
    "sdk_pk_REPLACE_WITH_PUBLIC_KEY",
    "https://id.open4id.com/api",      // default API endpoint
    "com.example.game://open4id/callback",
    null,                              // default scope: openid profile email
    getPackageName()
);

client.bootstrap().whenComplete((bootstrap, error) ->
    runOnUiThread(() -> {
        if (error != null) {
            // Show an error and offer retry.
            return;
        }
        // Bind bootstrap to your login UI or offer guest sign-in.
    }));
```

The endpoint can be overridden for a non-production environment. For the
local Open4ID tunnel use `https://local.open4id.com/api` with the matching
development configuration. Bootstrap discovers enabled providers and the
catalog; call it before sign-in or presenting the login view.

For automatic startup, create `client.playBillingPayments(activity)` before
`client.start()` if launch restore should collect Play proofs. `start()`
bootstraps, waits for launch restore, and signs in as a guest only if no
session was restored and guest login is enabled. It returns a future and
coalesces concurrent starts. See [Sessions](README.md#sessions) for state
and offline behavior.

## Sign-in and account management

After bootstrap, choose one flow:

```java
client.continueAsGuest().whenComplete((session, error) -> {
    if (error == null) runOnUiThread(() -> {
        // Start the game for session.userId.
    });
});

// Alternative: authenticate an existing email account.
client.signInWithPassword(email, password).whenComplete((session, error) -> {
    // Handle success or error; dispatch UI work to the main thread.
});
```

Other account methods include `register`, `resendVerification`, `verifyEmail`,
`requestPasswordReset`, `resetPassword`, `linkEmail`, and `deleteAccount`.
Email verification and password reset require handling the links delivered to
the player. Link an email to the current guest before expecting that player to
sign in with credentials elsewhere. Account deletion is permanent; obtain
explicit confirmation.

## Built-in login UI

After bootstrap, bind the same client and snapshot to `Open4IDAuthView`:

```java
import com.open4id.sdk.ui.Open4IDAuthView;

Open4IDAuthView login = new Open4IDAuthView(this);
login.setAuthClient(client);
login.setBootstrap(client.getBootstrap());
login.setLocale("en"); // en (default), fr, tr, ja, ko; others fall back to en
login.addAuthListener(new Open4IDAuthView.AuthListener() {
    @Override public void onSignedIn(String provider) { /* show the game */ }
    @Override public void onSignedOut() { /* show sign-in */ }
    @Override public void onAccountDeleted() { /* clear account UI */ }
});
setContentView(login);
```

The view renders available providers, guest, email, registration, and account
actions from the bootstrap configuration. `guest_enabled` controls the
capability; `guest_button_visible` controls its presentation. The SDK also
offers `Open4IDLoginDialog` for modal presentation; see the
[login view reference](README.md#login-view-comopen4idsdkui) and
[`android-sdk-minimal-ui`](../../examples/android-sdk-minimal-ui).

## Social sign-in

Enable and configure each provider in the Portal and the provider's console.
GitHub, Facebook, and Apple use Custom Tabs and provider-specific Portal
bridge URLs; register those exact bridge URLs with each provider and forward
the returned deep link. For a custom-scheme callback the default bridge is
`https://app.open4id.com/<provider>-callback/<package>`.

Google requires the Play Services runtime dependency, a matching Android
OAuth client with the package and signing certificate SHA-1, and the
configured web client. The native SDK's Google code-acquisition seam needs a
host implementation; the minimal UI example's `SocialAuthClient` shows the
account picker and result forwarding. See
[social sign-in](README.md#headless-flows) for provider-specific details.

## Sessions and events

`getSession()` reads the current session. Use `ensureSession` before
operations requiring a fresh token; `refresh()` rotates a session and
`signOut()` clears it and attempts server revocation. `isAuthenticated()`
checks access-token freshness, not whether a stored session exists.

With the default Android initialization, the SDK persists the session in
private `open4id_session` SharedPreferences. Device backup may restore it
after reinstall. Hosts can provide a `SessionStore` for different storage;
protect session data and do not log tokens.

`onAuthStateChanged` reports sign-in, refresh, sign-out and deletion. The
SDK also offers `onEvent` and `subscriptionState`; callbacks may require
dispatching to the main thread. See [Sessions](README.md#sessions) and
[SDK events](README.md#sdk-events-one-listener) for the exact APIs.

## Payments and entitlements

Configure Play products and the Open4ID catalog before opening a shop. The
built-in store resolves prices from Play and sends proofs to the Core API:

```java
import com.open4id.sdk.Open4IDPlayBillingStore;

Open4IDPlayBillingStore store = client.playBillingPayments(this);
store.loadProducts().whenComplete((products, error) -> {
    // Render resolvable catalog rows and prices.
});
store.purchase("com.example.premium").whenComplete((outcome, error) -> {
    // Grant only after verified server acceptance; pending/cancelled are not success.
});
```

Use `restore()` to reconcile purchases and `client.entitlements()` to read
server-derived grants. A cached or missing snapshot is not proof of
non-ownership; distinguish unknown from locked. Consumables require
idempotent fulfillment keyed by the server's transaction reference; finished
consumables cannot always be recovered from store proofs. Ownership conflicts
require the player to sign in to the owning account.

Only acknowledge or consume after server verification. Test Play purchases
with an appropriate Play-distributed build and license tester. See
[Payments and entitlements](README.md#payments-and-entitlements) for
restore, headless proofs, offline state, and subscription states.

## Tracking and server callbacks

`client.appOpen()` sends an optional app-open event.
`client.trackEvent("level_completed")` sends an explicitly declared
publisher event; tracking is buffered and best-effort. Declare event names
in the Portal and respect player privacy settings. `setTrackingEnabled(false)`
opts out of publisher events.

When enabled in the Portal, a fresh sign-in can send a best-effort login
receipt to your server. The server must verify the token server-to-server;
delivery failure does not invalidate the player's session. See the
[reference](README.md) for `notifyServer` and callback errors.

## Errors, security, and troubleshooting

- **Bootstrap fails:** check endpoint, environment, public key, enabled
  Android platform and exact package name.
- **Guest returns `client.player.invalid_request`:** check the enabled guest
  policy and native callback/package binding. Ensure the deployed backend
  supports native custom-scheme redirects.
- **Social callback times out:** check the manifest, callback forwarding,
  and provider bridge registration; use a real device for provider testing.
- **Play product unavailable:** check the package, product IDs, Play
  distribution, tester account and billing permission.
- **Network errors:** provide retry UI; do not assume an offline player has
  no purchases.

SDK errors carry stable keys and codes; inspect the cause of an exceptional
future rather than branching on localized UI text. Never embed private keys,
provider secrets, or `sdk_sk_...` in an app. Use HTTPS for deployed services
and avoid logging tokens or purchase proofs.

## The optional auth bridge

If you would rather not wire the sections above yourself, add the optional
`open4id-auth-bridge` artifact (`com.open4id:open4id-auth-bridge:1.2.0` on
Maven Central; source module `:open4id-auth-bridge` in this repository).
It is a thin, instance-based layer **on top of** the SDK you just learned:
same configuration values, same flows, same errors — plus the Android
lifecycle plumbing every game otherwise copies.

What it does for you:

- Builds a validated `BridgeConfig` (same fields as `configure(...)` plus
  login-dialog presentation: app name and locale).
- Attaches/detaches to your `Activity` without static references, creates
  the built-in Play Billing store **before** the first bootstrap, and
  re-syncs state when the activity is recreated.
- Opens/closes the built-in login dialog for you, including the
  bootstrap-first dance, back-press handling, and dismiss cleanup.
- Caches and forwards social deep links and forwards Google activity
  results to your own sign-in client (`AuthClientProvider` +
  `ActivityResultHandler` keep Google Sign-In in your app, never in the
  bridge).
- Reports every outcome as a semantic event (`auth.signedIn`,
  `auth.bootstrapFailed`, `payment.result`, `entitlements.changed`, ...)
  on the main thread, with stable payload keys. Map those to your game's
  own event bus or scripting ids — the bridge never touches Lua or any UI
  framework.

Add it next to the core SDK:

```gradle
dependencies {
    implementation 'com.open4id:open4id-sdk:1.2.0'
    implementation 'com.open4id:open4id-auth-bridge:1.2.0'
}
```

Minimal start:

```java
Open4IDAuthBridge bridge = new Open4IDAuthBridge(config, event -> log(event.name));
bridge.attach(activity);
bridge.start();
// later, in onDestroy:
bridge.release();
```

Dependency isolation is preserved: the bridge depends only on
`open4id-sdk` — no ads SDK, no Google Mobile Ads, no UMP, no Play Services
Auth. See the [bridge section in the README](README.md#optional-auth-bridge-open4id-auth-bridge)
for the full operation list, lifecycle contract, and the `bridge.*` error
codes.
