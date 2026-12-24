# Open4ID minimal Android ads sample (ads bridge)

The ads variant of [`android-sdk-minimal`](../android-sdk-minimal): the same
headless core-SDK flows (register, sign in, guest, refresh, sign out, Play
Billing payments) plus the **Open4ID ads bridge** (`Open4IDAdsBridge`) —
configure, UMP-gated Google Mobile Ads initialization, default and centered
320dp banners, banner removal, interstitial, and rewarded.

Same `applicationId` (`com.open4id.example.android`) and redirect URI as the
other Android examples — installing one replaces the other on the device.

## What the ads buttons do

1. **Ads: configure + initialize** — creates a fresh `Open4IDAdsBridge` from
   the current fields with a standalone configuration and calls
   `initializeAds()`. The bridge fetches the ads block off the main thread,
   verifies the manifest meta-data, applies the configured test devices, runs
   UMP consent, and initializes the Google Mobile Ads SDK. Typed failures
   (`ads.disabled`, `ads.config.missing_app_id`, `ads.bridge.*`, …) arrive as
   `ads.error` semantic events and are logged, never crash.
2. **Ads: banner** — opens a minimal ads screen and calls
   `showBanner("bottom")`: the default full-width adaptive banner pinned to the
   bottom of the root view.
3. **Ads: centered banner (320dp)** — additive narrow banner demo:
   `showBanner("bottom", 320)` caps the adaptive banner at 320dp and centers it
   horizontally in the root view (larger values clamp to the root width).
4. **Ads: hide banner** — calls `hideBanner()`, removing the managed banner.
5. **Ads: interstitial / rewarded** — present full screen through the bridge;
   `ads.rewardEarned` (`format`, `amount`) and `ads.dismissed` (`format`)
   events log the outcomes.

A format without a Portal unit id answers `ads.format_not_configured` — that
is the SDK's fail-fast contract, not a sample bug. Semantic events
(`ads.initialized`, `ads.error`, `ads.rewardEarned`, `ads.dismissed`,
`ads.consentChanged`) are also printed on the same log console.

The **Endpoint** field defaults to `https://id.open4id.com/api`.

## Build wiring

- Core SDK: published `com.open4id:open4id-sdk:1.2.0` (Maven Central).
- Ads SDK: published `com.open4id:open4id-ads-sdk:0.3.0` (Maven Central).
  `play-services-ads` comes from the ads SDK itself (`api`), so this example
  adds no Google dependency of its own.
- Optional ads bridge: published `com.open4id:open4id-ads-bridge:0.3.0`
  (Maven Central). It depends only on the ads SDK (never on the core auth SDK)
  and adds Activity attach/detach wiring, initialization ordering, the
  pending-action queue, banner layout, and semantic events.

```gradle
dependencies {
    implementation 'com.open4id:open4id-sdk:1.2.0'
    implementation 'com.open4id:open4id-ads-sdk:0.3.0'
    implementation 'com.open4id:open4id-ads-bridge:0.3.0'
}
```

The activity supplies the root `ViewGroup` resolver (`() -> adsBannerRoot`),
attaches/detaches the bridge to its lifecycle, and installs the semantic event
listener. The example's `adsGuard()` keeps the direct "configure + initialize
first" flow readable; hosts that prefer the bridge's queue can call
`showBanner`/`showInterstitial`/`showRewarded` before initialization and the
bridge flushes them in order after success.

## Manifest

The Google Mobile Ads initializer crashes any app that lacks the AdMob
application id meta-data, so the manifest carries Google's official test
app id (`ca-app-pub-3940256099942544~3347511713`) — the sample never serves
real ads. Replace it with your application's AdMob app id from the Portal's
Ads tab when you reuse this code.

## Prerequisites

In the Publisher Portal:

1. Enable the Android platform for your application's package name and
   register the redirect URI
   `com.open4id.example.android://open4id/callback` (or use your own package
   and redirect URI).
2. Enable email/password and guest sign-in for the core SDK buttons.
3. Open the **Ads** tab for the target environment, enable **AdMob —
   Android**, and save the AdMob app id plus at least one unit id. Google's
   test ids work:
   - banner: `ca-app-pub-3940256099942544/6300978111`
   - interstitial: `ca-app-pub-3940256099942544/1033173712`
   - rewarded: `ca-app-pub-3940256099942544/5224354917`
4. Optional: add test device hashes to always receive test ads on physical
   devices. Google Mobile Ads logs the hash with "Use this device id to
   register test devices".

See the [Open4ID Ads SDK User Guide](../../sdks/ads/android-sdk/USER_GUIDE.md)
for the full integration reference.

## Build and run

```sh
cd examples/android-ads-minimal
gradle :app:installDebug
```

The sample fields are prefilled with an example application. Replace the
application id, public key, environment, and package name with your
Publisher Portal application values.
