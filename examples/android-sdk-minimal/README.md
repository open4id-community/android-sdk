# Open4ID minimal Android sample (auth bridge)

The smallest published-SDK integration for the optional auth bridge,
`com.open4id:open4id-auth-bridge:1.2.0`: one activity with editable publisher
fields driving `Open4IDAuthBridge` — no custom login view, no social flows, no
build tricks. It exercises the launch `appOpen()` analytics ping, bootstrap,
email register/sign-in, guest sign-in, the built-in login dialog, session
refresh, sign-out, and Play Billing payments against the published Maven
Central artifacts.

The bridge owns the host orchestration: it validates and applies the publisher
configuration (injected by this app, never baked into the bridge), creates the
built-in Play Billing store before any bootstrap, configures the client, and
delivers semantic events (`auth.bootstrapSucceeded`, `auth.bootstrapFailed`,
`auth.stateChanged`, `auth.signedIn`, `auth.signedOut`, `auth.registered`,
`auth.error`, `payment.result`, `entitlements.changed`) on the main thread.
It depends only on `com.open4id:open4id-sdk` — no ads SDK, Google Mobile Ads,
UMP, or Play Services Auth.

## Prerequisites

1. An Open4ID application with a development environment, a public SDK
   key (`sdk_pk_...`), and email/password + guest login enabled
   (Publisher Portal → Applications → Authentication). The form comes
   prefilled with the dev `Login Show Case` values.
2. No dashboard changes needed: this example shares the package
   (`com.open4id.example.android`) and redirect URI
   (`com.open4id.example.android://open4id/callback`) already
   registered for the SDK `sample` app — the android platform entry
   and the exact OAuth redirect URI cover all three apps.

> All Android examples use the same `applicationId`, so installing
> one replaces the other on the device — install and test one at a
> time. Replace the values with your own application to use it
> elsewhere (then the package + redirect URI registration in the
> Portal applies to your new package).

## Build wiring

```gradle
dependencies {
    implementation 'com.open4id:open4id-sdk:1.2.0'
    implementation 'com.open4id:open4id-auth-bridge:1.2.0'
}
```

The bridge is constructed with a host-owned `BridgeConfig` (built from the
editable fields), an `AuthClientProvider` that creates the SDK client, and a
`BridgeEventListener`. `MainActivity` retains the client from its provider for
the few raw surfaces the bridge does not wrap (the product catalog, ledger
purchases list, and Play price resolution); purchases and restores run through
`bridge.purchaseProduct(...)` and `bridge.restorePurchases(...)`. Changing any
field releases the old bridge and builds a fresh one because a bridge's
configuration is immutable.

## Run

```sh
cd examples/android-sdk-minimal
gradle :app:installDebug   # no wrapper is checked in; use system gradle
```

Click through: **1. Bootstrap** (public discovery, no secrets) →
**2a. Register** (sends the 24h verification email) or **2b. Sign
in** / **2c. Continue as guest** / **2d. Open login dialog** → **3. Refresh**
(rotates only near expiry) → **4. Sign out** (revokes server-side, clears
memory). SDK failures render as stable error keys (`client.*`, `system.*`,
`bridge.invalid_config`, …), and the semantic bridge events are logged on the
same console.

## Payments (Play Billing)

**5. Payments (Play Billing)** opens a self-contained payments screen backed
by the bridge-created built-in store:

- The catalog comes from the bootstrap snapshot (`payments().products()`),
  filtered to `google_play` rows — the product ids must exist in the
  Play Console for the package. The screen loads the shop with Play prices
  (`store().loadProducts()`); rows Play cannot resolve are logged as
  unresolvable (a Buy button would be disabled), a store *error* fails the
  load.
- **Buy with Play Billing** runs `bridge.purchaseProduct(productId)`: the real
  Play sheet (a license-tester account buys with a test instrument) →
  `verifyTransaction` (one_time/subscription) or `verifyConsumable`
  (consumable, which returns a `transactionRef` receipt instead of
  entitlements) → acknowledge/consume only after Core API accepts the
  proof (otherwise Play auto-refunds after three days). A cancelled sheet
  logs `cancelled`; ask-to-buy logs `pending` — a later restore picks it
  up. Every outcome also arrives as a `payment.result` semantic event.
- **Restore purchases** and the screen-open restore both call
  `bridge.restorePurchases(interactive)` — the ledger recompute plus the
  purchases Play reports for the store account (the proof source the store
  registered on creation, Play's `queryPurchasesAsync` over `INAPP` + `SUBS`).
  That makes the same call recover purchases after a restart (stored session)
  and after a reinstall (fresh guest; the store proof moves the anonymous
  binding). Restored purchases are acknowledged/consumed only after the
  server accepted every proof.
- **Paid state rehydrates on its own**: once per process, after the first
  bootstrap, the SDK refreshes a stored session's ledger rows or signs in
  as a guest and restores through the store's proof source. The session
  itself persists by default (private `open4id_session` SharedPreferences,
  which also rides Android Auto Backup), so the same player — guest
  included — and their purchases come back after a relaunch (and, via
  backup, usually after an uninstall/reinstall too). The main screen logs
  the change from `entitlements.changed`, and the payments screen shows the
  live rows.
- **List payment purchases** reads the player's ledger receipts
  (`payments().purchases()`) — how a game learns about consumable
  deliveries and refunds while webhook delivery is not implemented.
- **Refresh entitlements** calls `bridge.refreshEntitlements()`; entitlement
  changes from any source re-render the bottom panel.

The screen's log lines are the same ones the live smoke runbook
(`docs/tasks/PAYMENT_LIVE_SMOKE_RUNBOOK.md`) asserts, so this example
doubles as a manual payment harness.

## Notes

- `trackAppOpen()` fires once per launch in `onCreate` — a fire-and-forget
  cold-start ping (never fails, never blocks the startup path) that
  feeds the dashboard's opens/devices with the locally minted
  installation id (`open4id_device` SharedPreferences). Returning from
  the background does not ping: one launch is one open.
- Sessions persist by default in the private `open4id_session`
  SharedPreferences (and ride Android Auto Backup); pass a custom
  `SessionStore` in `BridgeConfig`, or `null` for memory-only.
- Bridge events are logged (`event <name> <payload>`) and mapped to UI/log
  updates: `auth.stateChanged` logs the signed-in/signed-out state, and
  `entitlements.changed` logs the paid-state summary and refreshes the
  payments panel.
- Social sign-in (Google/GitHub/Apple) is intentionally out of scope
  here — `open4id-auth-bridge` keeps Google Sign-In host-owned through
  `AuthClientProvider`; see `sdks/android/sample` for a Google provider and
  `../android-sdk-minimal-ui` for the drop-in login view.
