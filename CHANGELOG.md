# Changelog

All notable changes to the Open4ID Android SDK are documented here.
Coordinates: `com.open4id:open4id-sdk` and `com.open4id:open4id-ads-sdk` on
Maven Central.

## Ads SDK (`com.open4id:open4id-ads-sdk`)

### 0.3.0 (2026-12-24)

New optional bridge artifact `com.open4id:open4id-ads-bridge` (ships alongside
the ads SDK):

- Lifecycle-aware, instance-based host bridge over the ads SDK: attach/
  detach/re-attach and release, no static `Activity` references, all UI
  work and listener callbacks on the main thread, blocking standalone
  configure off the main thread.
- Configuration either as standalone bootstrap fields (`appId`,
  `environment`, `publicSdkKey`, `packageName`, optional `endpoint`) or as
  an already-parsed `AdsConfiguration` (no network call); the
  `open4id-ads-sdk` dependency stays the only Open4ID dependency (no core
  SDK).
- UMP-gated initialization through `Open4IDAds.initialize(Activity, …)` with
  the existing typed `ads.consent.*` errors; concurrent/retried init calls
  never stack duplicate consent forms; consent status, `canRequestAds`,
  `privacyOptionsRequired`, and the privacy options form are exposed
  without UMP types.
- Pending-action queue: ad operations requested before initialization are
  flushed in order on success; failure clears the queue, emits an error,
  and permits retry.
- Banner (top/bottom through a host root view with clean replacement;
  optional centered max width in dp via `showBanner(position, maxWidthDp)`),
  interstitial, and rewarded presentation through the SDK's controllers,
  reporting semantic events with stable payload keys: `ads.initialized`,
  `ads.error`, `ads.rewardEarned` (`format`, `amount`), `ads.dismissed`
  (`format`), `ads.consentChanged`.
- Typed error mapping: SDK failures keep their `ads.*` codes; bridge-only
  state/config codes are `ads.bridge.not_configured`,
  `ads.bridge.invalid_configuration`, `ads.bridge.detached`,
  `ads.bridge.no_root_view`, `ads.bridge.unexpected`.
- 52 pure-JVM unit tests over injectable seams (configuration, init/queue
  ordering, retry, duplicate-init guard, consent mapping, privacy form,
  banner replace/remove, interstitial/rewarded callbacks, lifecycle
  re-attach/release, main-thread delivery, and dependency isolation).
- **Example**: `examples/android-ads-minimal` now drives
  `Open4IDAdsBridge` for configure/UMP-gated initialize, default and centered
  320dp banners (`showBanner(position, 320)`), hide banner, interstitial,
  rewarded, and semantic events, while keeping its direct core auth/payments
  flows.

### 0.2.0 (2026-12-23)

Google UMP consent flow (GDPR / EU user consent policy compliance):

- `Open4IDAds.initialize(Activity, InitializeListener)` gathers consent
  through Google's UMP SDK (certified CMP, TCF v2.2) before starting the
  Google Mobile Ads SDK: consent info refresh on every launch, consent form
  when required, GMA startup gated on `canRequestAds()`. Previous-session
  consent is honored (fast path right after the update request); consent
  failures surface through the new `InitializeListener.onError` default with
  `ads.consent.update_failed` / `ads.consent.form_failed` /
  `ads.consent.not_granted`.
- Consent queries without UMP type leakage: `consentStatus(Context)`
  (`unknown | not_required | required | obtained`), `canRequestAds(Context)`,
  `privacyOptionsRequired(Context)`, and `showPrivacyOptionsForm(Activity,
  InitializeListener)` for the always-available privacy settings entry point.
- `initialize(Context, InitializeListener)` keeps its old behavior (no
  consent gathering) for hosts with their own certified CMP; documented in
  USER_GUIDE.md.
- New dependency `com.google.android.ump:user-messaging-platform:4.0.0`
  (implementation scope; no UMP types in the public API).
- New `ConsentStatusNameTest`; 13 pure-JVM tests.

### 0.1.0 (2026-12-20)

Initial release.

- `Open4IDAds.configure(...)` (standalone bootstrap) and
  `configure(AdsConfiguration)` (host-injected ads block); both throw
  `AdsException.disabled` uniformly when the Portal block is disabled.
- `Open4IDAds.initialize(Context, InitializeListener)` wraps Google Mobile Ads
  startup, verifies the mandatory manifest `APPLICATION_ID` meta-data first
  (typed `ads.config.missing_app_id` instead of the GMA runtime crash), and
  applies the configured test devices before the first request.
- `Open4IDAdsBanner`, `Open4IDAdsInterstitial`, `Open4IDAdsRewarded` with
  fail-fast typed errors.
- Pure-JVM configuration-layer tests (11 tests); ad serving itself is
  verified through the manual device checklist in USER_GUIDE.md.

## 1.2.0 (2026-12-24)

- **New optional artifact `open4id-auth-bridge`** (module
  `:open4id-auth-bridge`, namespace `com.open4id.sdk.bridge`, main class
  `Open4IDAuthBridge`): an additive, instance-based, lifecycle-aware host
  bridge around the core SDK. It owns the host orchestration every game
  otherwise copies — attach/detach/re-attach with no static Activity
  references, built-in Play Billing store created before bootstrap/launch
  restore, login-dialog open/close/back/dismiss lifecycle, deep-link
  caching/forwarding, Google activity-result forwarding through a
  host-owned client provider (`AuthClientProvider` + `ActivityResultHandler`),
  session flows, tracking, and passive/interactive restores, purchases, and
  entitlements. Outcomes are reported as semantic events
  (`auth.bootstrapSucceeded`, `auth.bootstrapFailed`, `auth.signedIn`,
  `auth.signedOut`, `auth.accountDeleted`, `auth.stateChanged`,
  `auth.registered`, `auth.error`, `entitlements.changed`,
  `payment.result`) with stable snake_case payload keys and primitive
  values — no Lua event ids, no SDK UI types. Errors keep the SDK's stable
  codes; bridge-only codes cover bridge state/config only
  (`bridge.invalid_config`, `bridge.not_configured`, `bridge.detached`,
  `bridge.released`, `bridge.store_unavailable`, `bridge.dialog_unavailable`).
  The bridge depends only on `open4id-sdk` — no `open4id-ads-sdk`, Google
  Mobile Ads, UMP, or Play Services Auth; Google Sign-In stays host-owned.
  Callbacks and dialog presentation run on the main thread (injectable
  dispatcher); operations never block on SDK futures. Ships in lockstep
  alongside 1.2.0; the existing `open4id-sdk` artifact and its public API
  and dependencies are unchanged.
- **Examples**: `examples/android-sdk-minimal` now uses
  `Open4IDAuthBridge` (host `AuthClientProvider`, built-in store, bridge
  purchases/restores/entitlements/tracking, semantic events) while retaining
  the raw client it created for catalog/purchases/Play-price surfaces;
  `examples/android-sdk-minimal-ui` remains the direct raw-SDK reference at
  `1.2.0`.

## 1.1.2 (2026-12-05)

- **Publisher receipts no longer carry Core API telemetry**: the
  `server_callback` login receipt is the only request to a publisher-defined
  URL. It now omits `X-Open4ID-SDK-Version` and `X-Open4ID-Api-Version`,
  matching iOS and JavaScript; Core API requests still send both. No API
  change.

## 1.1.1 (2026-12-05)

- **Installation registration on bootstrap**: `bootstrap()` now sends the
  locally minted `device_id`, so the publisher dashboard counts a new
  installation even when the host never calls `appOpen()`. The Core API
  registers the id in `app_devices` without touching open counters or player
  attribution; an older server rejects the unknown field, so this release
  requires a Core API that accepts it.
- **Version telemetry**: every Core API request now carries
  `X-Open4ID-SDK-Version` (`1.1.1`) and `X-Open4ID-Api-Version`; the server
  stores the SDK version as `last_sdk_version` and never uses it for
  validation or authorization.

## 1.1.0 (2026-12-02)

- **UI locales**: the login dialog and auth view ship `fr`, `tr`, `ja`, and
  `ko` message tables next to `en` (default) and the undocumented `vi`.
  `setLocale("fr" | "tr" | "ja" | "ko")`; unknown tags fall back to English.
  `UiMessages` key parity is enforced by the test suite.

## 1.0.3 (2026-11-29)

- **Play Billing purchase-state fix**: the built-in Play store's state
  constants now match Google Play Billing (`PURCHASED = 1`, `PENDING = 2`).
  Previously they were reversed, so a completed purchase was reported as
  `pending` and never verified, while a genuinely pending purchase could be
  verified. Unknown states now fail closed instead of being verified.
- **Publisher events**: `trackEvent(name)` / `trackEvent(name, value)` sends
  `POST /client/events`, the explicit counterpart of the automatic
  `appOpen()` ping. Events are batched (20 events or 10 s), retried on
  network/`429`/`5xx` up to five times with backoff, persisted in private
  `open4id_events` SharedPreferences (100 events / 7 days) so a process death
  does not lose the tail, and attributed to the signed-in player when a
  session exists. `trackEvent()` returns an already-completed future: it
  never blocks and never fails, and an invalid name/value is dropped.
  `setTrackingEnabled(false)` clears the buffered and persisted queue and
  stops sends — `appOpen()` is unaffected. Numbers are at-least-once: a retry
  can inflate counts.
- The app version (`versionName`) is now resolved once per process instead of
  on every app-open/event payload.

## 1.0.2 (2026-11-21)

- **Guest identity continuity**: guest authorization requests now carry the
  persisted SDK installation identifier so repeated guest sign-in on the same
  installation preserves the guest identity.
- Player API request bodies consistently include the existing `device_id`
  attribution field.

## 1.0.0 (2026-11-15)

- **App-open analytics**: `appOpen()` sends the fire-and-forget cold-start
  ping to `client/app_open` with a locally minted installation id
  (`deviceIdentifier()`, random UUID v4 persisted in SharedPreferences file
  `open4id_device`; memory-only outside Android or when storage fails). The
  ping never fails the caller; the server stores only a salted hash of the
  id. `Open4IDAuthClient.resetDeviceId(context)` is the debug/support reset
  hook. Every payment call now rides the same id beside the session
  (`device_id`/`device_platform` body fields) — attribution metadata the
  server hashes and never lets alter the money path.
- **Interactive restore for "Restore purchases" (`restoreInteractive()`).**
  The built-in Play store gains the cross-platform analogue of the iOS
  SDK's interactive restore. It connects the Play Billing client
  explicitly, runs the same ledger restore as `restore()`, and sets
  `RestoreResult.storeSynced = true`, so `verified == 0` from that call is
  the honest "this Play account owns none of our products" answer instead
  of the passive path's "Play reported nothing".
- **Suspended subscriptions in the interactive query.** The interactive
  collection asks Play for suspended subscriptions
  (`includeSuspendedSubscriptions`), so a subscription in its grace period
  or on hold still produces a proof. The passive `restore()` keeps Play's
  default and omits them.
- **No cancellation error on Android.** Unlike iOS there is no store
  sign-in sheet and no consumer-cancellable step: the purchase follows the
  device's Play account, and Play exposes no force-refresh of its local
  purchase cache (billing 9 removed `queryPurchaseHistoryAsync`). A failed
  connection stays `SdkStoreUnavailableError` (`160003`, retryable) and
  makes no ledger request.
- **`RestoreResult.storeSynced`** (additive, default `false`), `true` only
  from `restoreInteractive()`.
- **Bearer-proved player calls rotate a stale token.** `deleteAccount()`,
  `linkEmail(email, password)`, and `getUser()` now refresh an access token
  that has passed its 900 s lifetime before the request, through the same
  `ensureSession` path the payment calls use. Previously they sent the stored
  token verbatim, so ~15 min after sign-in the server answered `401`
  (`client.player.invalid` on the wire) and, for deletion, the call failed
  while still clearing the local session. Signed out they still fail with
  `client.auth.not_authenticated`; none of them mints a guest. Device-confirmed
  on a moto g86 power 5G: with an hours-old stored session restored, delete
  succeeds where the pre-fix build answered
  `Account deletion failed. Try again. (client.player.invalid)`.
- The passive `restore()`, `payments().restore()`, and the automatic launch
  restore are unchanged.
- Tests: `Open4IDPlayBillingStoreTest` covers connect-before-collect, the
  widened query, the connect-failure path (retryable, no ledger request),
  the store-connected/ledger-only degradation, and the passive path never
  setting `storeSynced`.
- Samples: the `android-sdk-minimal` and `sdks/android/sample` **Restore
  purchases** buttons use `store.restoreInteractive()`; the startup restore
  stays passive.
- Device-verified on a moto g86 power 5G with a licence-tester account: after
  an uninstall/reinstall, two independent fresh guests each recovered the
  purchase with no Play sheet (`verified=1`, passive `storeSynced=false`,
  interactive `storeSynced=true`).

## 0.8.0 (2026-11-12)

- **One event surface (`onEvent` parity).** `client.setEventListener`
  delivers one `Open4IDEvent` for every state change a host used to
  re-publish itself: `AUTH` (sign-in/sign-out/refresh/deletion, with the
  sign-in method in `message`), `PRODUCTS` (bootstrap catalog
  `catalog:N` and `loadProducts` `store:N`), `ENTITLEMENTS` (publish and
  the cleared signed-out snapshot), `PURCHASE` (verify outcomes,
  including a non-grantable consumable state), and `RESTORE`
  (verified/rejected/conflict summary — including the silent launch
  restore). The `TRANSACTION` kind exists so one branch handles both
  platforms: Play reports store-initiated completions through queries,
  which surface as `RESTORE`. Events fire on the main thread by default
  (`setCallbackExecutor` chooses another; `null` = publishing thread);
  the typed listeners keep working unchanged.
- **`subscriptionState(productId)` (iOS parity).** `Open4IDEntitlements`
  and a client sugar return `ACTIVE`, `GRACE`, `EXPIRED`, `NONE`, or
  `UNKNOWN` for one catalog product, reading the live bootstrap catalog
  and the catalog captured by the built-in store's last `loadProducts()`.
  `UNKNOWN` means "checking" — no snapshot yet, a product unknown to both
  catalogs, or a consumable without entitlement keys.
- **`start()` (iOS parity).** One-call launch: bootstrap, wait for the
  once-per-process launch restore (paid state settled), then return the
  stored session or sign in as a guest. Single-flight (concurrent
  callers share one sequence), retryable after a failure, and never
  replaces a stored session with a guest. Guest login disabled with
  nothing stored fails with `client.auth.not_authenticated`.
- **Guest login split from the guest button.** `guest_enabled` stays the
  server capability (guest identities, guest-bound payments); the new
  `guest_button_visible` bootstrap flag only decides whether the built-in
  dialogs render "Continue as guest". It defaults to `guest_enabled` when
  absent, so older bootstraps behave exactly as before. Anonymous checkout is
  `guest_enabled = true` with `guest_button_visible = false`. Exposed as
  `AuthTypes.LoginReadiness.guestButtonVisible` and
  `AuthLayout.Model.guestButtonVisible`.
- **Purchase preflight.** `Open4IDPlayBillingStore.purchase` now checks for a
  usable identity before opening the Play sheet: with no session and guest
  login disabled it throws `client.auth.not_authenticated` instead of
  charging a player whose verify would be rejected. Hosts get
  `Open4IDAuthClient.canPurchase()` and `requiresSignIn()` for shop gating
  (fail-closed before the first bootstrap). The guest identity is still
  minted only after the player confirms the sheet.

## 0.7.0 (2026-11-12)

- **Time-aware entitlement usability (iOS parity).**
  `Entitlement.isUsable` now treats a cached `active` row past its
  `expiresAt` as unusable (the server recomputes on read, but between
  refreshes the client owns the check), while a `grace` row keeps its
  original (past) expiry by design — the grace-window end is server-side
  and arrives as the next state on a later read. Parsed dates
  (`expiresAtDate()`/`grantedAtDate()`/`updatedAtDate()`,
  `remainingSeconds()`), `has(key, atMillis)`, snapshot and client
  `hasAny(List)`, `isPurchased(productId)` (catalog row → entitlement
  keys), and `entitlement(key)` round out the surface.
- **Launch restore reconciles with the store.** When a proof source is
  registered, the stored-session hydration now also submits the store's
  current receipts instead of only refreshing the ledger: renewals
  recorded only by the store, and purchases made before persistence
  existed, repair themselves at launch without a Restore tap.
- **Session survives reinstall via Auto Backup.** The default
  `SharedPreferences` store (`open4id_session`) is private app data and
  rides along with Android Auto Backup / device transfer when the host
  keeps `android:allowBackup="true"` (the modern default), so the same
  guest account returns after an uninstall/reinstall on most devices.
  When a backup does not restore, the launch restore (below) recovers
  purchases from the store account. The README persistence section was
  corrected to match the shipped default (persisted by default,
  memory-only only outside Android).
- **Paid state survives a restart (launch restore).** After the first
  `bootstrap()` that advertises a payments catalog, the SDK rehydrates paid
  state once per process: a stored session refreshes its ledger rows, and a
  missing session signs in as a guest (when guest login is enabled) and
  restores through the registered proof source — so a package bought in a
  previous run is active again after relaunch without host code. The result
  arrives through `entitlements().onChanged` like every other publish; a
  failure stays silent and leaves paid state "unknown" (the host's explicit
  `restore()` / `refresh()` still work unchanged). Opt out with
  `payments().setAutoRestoreOnLaunch(false)` set before the first
  `bootstrap()`. Creating `playBillingPayments(...)` after the bootstrap
  runs one idempotent retry with the built-in proof source, so a store set
  up late still repairs a session that did not survive the restart.

## 0.6.0

- **Built-in Play Billing store**: `client.playBillingPayments(activity)`
  returns a store that owns the whole purchase lifecycle, the Android
  analogue of the iOS SDK's `storeKitPayments()`:
  `loadProducts()` resolves the `google_play` catalog rows with Play prices
  (rows Play cannot resolve come back flagged, a store *error* fails the
  load), `purchase(product|productId)` opens the Play sheet and verifies
  through Core API — `verifyTransaction` for one_time/subscription,
  `verifyConsumable` for a consumable — then acknowledges (or consumes)
  only after the server accepted the proof. The outcome is one value to
  branch on: `verified` (grant from `entitlements`/`receipt`), `pending`
  (ask-to-buy; a later restore picks it up), `cancelled`. The store
  registers itself as the payments proof source, so
  `payments().restore()` / `store.restore()` is self-sufficient after a
  restart and after a reinstall (fresh guest; the store proof moves the
  anonymous binding), and `store.restore()` finishes restored purchases
  (consume consumables, acknowledge the rest) only after the server
  accepted every proof. Connection handling (billing 9.x, one-time pending
  purchases, auto service reconnection, main-thread sheet) lives inside
  the SDK. Hosts must declare `com.android.vending.BILLING`; the store is
  inert without Play services (typed `SdkStoreUnavailableError`).
  The store dependency is now part of the artifact: the headless surface
  (Unity IAP hosts forwarding purchase tokens) is unchanged, so the
  contract becomes "no *mandatory* store dependency".
- Play Billing 9.1.0 ships as an `api` dependency of the SDK artifact.

## 0.5.0

- **Google Play consumables**: catalog entries of type `consumable` are
  Play-only with an empty entitlement list, and `PaymentProduct.isConsumable()`
  identifies them. `verifyConsumable(proof)` re-verifies the purchase, has Core
  API consume it server-side (which acknowledges it and stops the three-day
  auto-refund), and returns a `ConsumableReceipt` with a stable
  `transactionRef` (`ptx_...`, never the purchase token), `quantity`,
  `refundedQuantity`, and a delivery state (`delivered`, `already_delivered`,
  `pending`, `refunded`). Open4ID does not own item balances: the game grants
  items keyed by `transactionRef` and reverses them on a refund.
  `purchases()` reads the player's ledger receipts for reconciliation, because
  webhook delivery is not implemented; it supports partial refunds via
  `refundedQuantity` and `PaymentPurchase.isPartiallyRefunded()`. A consumable
  never publishes an entitlement snapshot.
- **Headless payments and entitlements**: new `Open4IDPayments`
  (`payments()`), `Open4IDEntitlements` (`entitlements()`), and the
  `PaymentTypes` value types. The SDK never opens a purchase sheet and
  adds no store dependency: the game buys through Unity IAP
  or the native Play Billing client and forwards the Play purchase token
  with `verifyTransaction(TransactionProof.googlePlay(...))`. Core API
  re-verifies the proof with Google before granting anything; the client
  assertion is only a hint.
- **Entitlement snapshot**: `entitlements().refresh()` reads the
  server-derived rows, `has(key)` is true only for `active`/`grace`, and
  `list()` keeps expired/revoked history. The snapshot is cleared when
  the signed-in player changes or signs out.
- **Catalog from bootstrap**: `payments().products()` returns the public
  `payments` block (product id, platform, type, entitlement keys) without
  a network call. A missing or malformed block yields a disabled catalog,
  never `null`.
- **Restore**: `payments().restore()` recomputes from the ledger;
  `restore(proofs)` accepts up to 20 optional proofs and reports
  `verified`/`rejected` counts plus `conflict` (valid proof, purchase owned
  by another credentialed account) with `hasConflict()`.
- **Restore proof source**: `payments().setProofSource(source)` registers the
  Play Billing client (or any store client) the host already owns, so
  `restore()` also submits the purchases the store reports for the account.
  One call then recovers a purchase both after a restart (stored session) and
  after a reinstall (fresh guest, same Play account), and the SDK keeps its
  zero store dependency. A source error, synchronous throw, or the 10 s bound
  degrades to a ledger-only restore and sets
  `RestoreResult.proofsUnavailable`; explicit `restore(proofs)` never consults
  the source, and `entitlements().refresh()` stays the ledger-only read.
- **Guest purchases**: `verifyTransaction` and `restore` sign in as a guest
  automatically when there is no session and the application allows guest
  login, so an anonymous purchase works without host code. With guest login
  disabled the call fails with `client.auth.not_authenticated`.
- **Store-account restore**: a store-verified proof moves the purchase only
  while the current owner is still an anonymous guest, so a reinstall or a
  fresh guest on the same Play account restores what it paid for. Once the
  owner has an email or social identity the purchase is sticky: verify fails
  with `SdkConflictError` and restore reports `conflict`, so a shared Play
  account cannot take a grant away from the paying account.
- **Proof hygiene**: `TransactionProof.toString()` redacts the purchase
  token, and the SDK never logs or persists proof material.
- **Token freshness**: every payment call (`verifyTransaction`,
  `verifyConsumable`, `purchases`, `restore`, `entitlements().refresh()`)
  rotates a stale access token through `ensureSession` first, so a session
  older than the 900 s token lifetime no longer fails with
  `auth.token.invalid` — the case for a store sheet left open past the
  token's life.
- **New typed errors**: `SdkStoreUnavailableError` (`160003`, retryable, still
  matches `SdkUnavailableError`), `SdkNotFoundError` (`130004`),
  `SdkConflictError` (`140006`, `client.payment.owned_by_another_account`),
  plus field-level validation errors for proof submissions.

## 0.4.1

- **GitHub provider mark**: `ic_open4id_github.xml` now draws the web app's
  canonical octocat (`apps/app.open4id.com/public/icons/github.svg`, viewBox
  98x96, the same artwork the iOS `ProviderMark` draws). The previous
  16-unit glyph closed its outline with a straight chord (a corrupted
  Bootstrap Icons variant), so the octocat rendered with a flat right edge.

## 0.4.0

- **Facebook Sign-In (Custom Tab)**: new `signInWithFacebook(callbackUri)`
  on the headless client and the `Open4IDAuthView` Facebook button
  (rendered between GitHub and Apple, the same order as the JS element).
  The SDK opens a Custom Tab at the Facebook OAuth dialog (pinned Graph
  API `v26.0`, `scope=email`) bound to the game callback URI — default
  the per-app Portal bridge
  `<portalOrigin>/facebook-callback/<package>` for custom-scheme
  redirects, overridable via `setFacebookCallbackUri` /
  `Open4IDLoginDialog.setFacebookCallbackUri` — then posts
  `facebook_code` + `facebook_redirect_uri` to
  `POST /client/player_facebook_authorize` exactly like the GitHub flow;
  the server exchanges the code with the Vault-backed App Secret and
  answers the same single-use PKCE-bound authorization code. Requires
  the Facebook provider enabled in bootstrap (`login.facebook`, parsed
  into `LoginReadiness.facebook`); the Portal bridge deep link completes
  through `completeDeepLink(Uri)` like GitHub/Apple. New exports:
  `deriveFacebookCallbackUri()` (Publisher preview derivation) and
  `defaultFacebookCallbackUri()`. Provider-unavailable and cancellation
  messages localized (English/Vietnamese).

## 0.3.3

- GitHub / Apple Custom Tab flows moved into `Open4IDAuthClient`
  (`openGitHubCustomTab` / `openAppleCustomTab` plus
  `completeDeepLink(Uri)`); hosts set the host `Activity` via
  `Open4IDAuthClient(Activity)` or `setHostActivity(Activity)` and forward
  deep links from `Activity.onNewIntent`. Sample/Flutter `SocialAuthClient`
  subclasses now only override the Google `getGoogleAuthorizationCode` seam
  (interactive `GoogleSignInIntent` picker; still requires
  `play-services-auth`).

## 0.3.2

- 7-argument `configure()` overload without the trailing `SessionStore`
  (defaults to the persisted snapshot store, memory-only without an app
  context). The 8-argument form is unchanged.
- `Open4IDLoginDialog.show(activity, client, bootstrap, locale,
  listener)` one-call bind-and-show returning the dialog, plus an
  explicit `close()` (same as `dismiss()`; sign-in still auto-closes
  unless disabled).

## 0.3.1

- Forgot-password email format check: `requestPasswordReset()` rejects
  malformed addresses locally with `SdkValidationError`
  (`fieldErrors.email = invalid`, same shape rule as Core API) without
  any network call; unknown addresses still get the generic success so
  responses never reveal registration state. Failures render a dedicated
  `invalid_email` message (English/Vietnamese) in `Open4IDAuthView`.
- First Maven Central release: `com.open4id:open4id-sdk:0.3.1`
  (signed AAR plus sources and javadoc jars).
