# Open4ID minimal Android ads sample (headless)

The ads variant of [`android-sdk-minimal`](../android-sdk-minimal): the same
headless `Open4IDAuthClient` flows (register, sign in, guest, refresh, sign
out, Play Billing payments) plus the **Open4ID ads SDK** — configure, Google
Mobile Ads initialization, banner, interstitial, and rewarded.

Same `applicationId` (`com.open4id.example.android`) and redirect URI as the
other Android examples — installing one replaces the other on the device.

## What the ads buttons do

1. **Ads: configure + initialize** — applies the application's ads
   configuration from the Publisher Portal's Ads tab, verifies the manifest
   meta-data, applies the configured test devices, and initializes the
   Google Mobile Ads SDK. Typed failures (`ads.disabled`,
   `ads.config.missing_app_id`, …) are logged, never crash.
2. **Ads: banner** — opens a minimal ads screen and loads a banner from the
   Portal-configured banner unit id.
3. **Ads: interstitial / rewarded** — loads and presents full screen; the
   rewarded callback logs the earned reward (type, amount).

A format without a Portal unit id answers `ads.format_not_configured` — that
is the SDK's fail-fast contract, not a sample bug.

The **Endpoint** field defaults to `https://id.open4id.com/api`.

## Build wiring

- Core SDK: published `com.open4id:open4id-sdk:1.2.0` (Maven Central).
- Ads SDK: published `com.open4id:open4id-ads-sdk:0.3.0` (Maven Central).
  `play-services-ads` comes from the ads SDK itself (`api`), so this example
  adds no Google dependency of its own. Since 0.2.0, initializing ads also
  gathers EU consent through the built-in UMP flow (see the
  [Ads SDK User Guide](../../ADS_USER_GUIDE.md), section 5).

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

See the [Open4ID Ads SDK User Guide](../../ADS_USER_GUIDE.md) for the full
integration reference.

## Build and run

```sh
cd examples/android-ads-minimal
gradle :app:installDebug
```

The sample fields are prefilled with an example application. Replace the
application id, public key, environment, and package name with your
Publisher Portal application values.
