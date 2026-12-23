# Open4ID Ads SDK for Android — User Guide

Step-by-step integration for AdMob ads in an Open4ID-powered Android game.

## Contents

1. [Configure AdMob in the Publisher Portal](#1-configure-admob-in-the-publisher-portal)
2. [Add the dependency](#2-add-the-dependency)
3. [Declare the AdMob app ID in your manifest](#3-declare-the-admob-app-id-in-your-manifest)
4. [Configure and initialize](#4-configure-and-initialize)
5. [EU consent (UMP, built in)](#5-eu-consent-ump-built-in)
6. [Serve ads](#6-serve-ads)
7. [Errors](#7-errors)
8. [Verifying on a device](#8-verifying-on-a-device)
9. [Notes](#9-notes)

## 1. Configure AdMob in the Publisher Portal

1. Sign in to the Publisher Portal and open your application's settings.
2. Open the **Ads** tab and pick the environment.
3. Enable **AdMob — Android**, paste the AdMob **app ID** (from the AdMob
   console: Apps → App settings) and the **unit IDs** for the formats you
   serve (banner, interstitial, rewarded — from Ad units; leave a field empty
   to not serve that format).
4. Optional: add **test device hashes** so your devices always receive test
   ads. The Google Mobile Ads SDK prints the hash for your device in logcat
   ("Use this device id to register test devices"); paste one hash per line,
   at most 20.
5. Save. The SDK applies the saved configuration when `configure` runs.

## 2. Add the dependency

```gradle
dependencies {
    implementation 'com.open4id:open4id-ads-sdk:0.2.0'
}
```

This artifact pulls in the Google Mobile Ads SDK. Games that do not serve
ads should not add it; the core `com.open4id:open4id-sdk` stays lean.

## 3. Declare the AdMob app ID in your manifest

```xml
<application …>
    <meta-data
        android:name="com.google.android.gms.ads.APPLICATION_ID"
        android:value="ca-app-pub-XXXXXXXXXXXXXXXX~YYYYYYYYYY" />
</application>
```

Use the same value the Publisher Portal's Ads tab holds for Android. The
value must be present and well-formed before `Open4IDAds.initialize` runs:
the SDK checks it and throws `AdsException` with code
`ads.config.missing_app_id`, which is easier to read than the Google Mobile
Ads initializer's runtime crash.

## 4. Configure and initialize

```java
import com.open4id.ads.*;

public class AdsSetup {
    public void setup(android.app.Activity activity) {
        new Thread(() -> {
            try {
                // Loads the application's ads configuration and applies it.
                Open4IDAds.configure(
                        "app_…",             // Open4ID application id
                        "production",        // development | sandbox | production
                        "sdk_pk_…",          // the app's public SDK key
                        activity.getPackageName());
                activity.runOnUiThread(() -> Open4IDAds.initialize(activity, listener));
                // The Activity variant gathers GDPR/TCF consent through the
                // UMP SDK first (section 5); `listener` implements both
                // onInitialized() and onError(AdsException).
            } catch (AdsException disabledOrFailed) {
                // ads.disabled: the Portal block is off — stay ad-free.
                // ads.config.* / ads.network: retry on next launch.
            }
        }).start();
    }
}
```

`configure` performs a blocking network call — call it from a background
thread. It uses the production endpoint
`https://id.open4id.com/api` by default. To target another Open4ID
deployment, pass the endpoint explicitly as the first argument:

```java
Open4IDAds.configure(
        "https://id.open4id.com/api",
        appId, environment, publicKey, packageName);
```

If your application already holds a parsed `AdsConfiguration`, hand it over
instead of loading it again:

```java
Open4IDAds.configure(adsConfiguration);
Open4IDAds.initialize(activity, listener);
```

`initialize` is safe to call on the main thread; pass an
`Open4IDAds.InitializeListener` to be notified once Google Mobile Ads is
ready (`onInitialized`) or the consent flow failed (`onError`, an
`ads.consent.*` code). The `initialize(Context, …)` variant keeps its old
behavior — no consent gathering — for hosts that run their own
Google-certified CMP.

## 5. EU consent (UMP, built in)

Serving personalized ads in the EEA/UK requires consent gathered by a
Google-certified CMP (Google EU user consent policy, GDPR/TCF v2.2). The
`Open4IDAds.initialize(Activity, InitializeListener)` variant runs Google's
UMP SDK for you, in Google's recommended sequence:

1. `requestConsentInfoUpdate` on every app launch.
2. `loadAndShowConsentFormIfRequired` — presents the privacy message when
   one is required; a no-op elsewhere.
3. Start the Google Mobile Ads SDK only when `canRequestAds()` is true —
   right after the update request (a previous session's decision) or once
   the form completes with consent.

```java
Open4IDAds.InitializeListener listener = new Open4IDAds.InitializeListener() {
    @Override public void onInitialized() { /* ads ready — serve now */ }
    @Override public void onError(AdsException error) {
        // ads.consent.update_failed | ads.consent.form_failed |
        // ads.consent.not_granted — keep playing without ads.
    }
};
Open4IDAds.initialize(myActivity, listener);
```

Host-readable consent queries (no UMP types leak into your code):

| Call | Meaning |
|---|---|
| `Open4IDAds.consentStatus(activity)` | `unknown` \| `not_required` \| `required` \| `obtained` |
| `Open4IDAds.canRequestAds(activity)` | Ad requests are allowed under the gathered consent |
| `Open4IDAds.privacyOptionsRequired(activity)` | A visible privacy options entry point is required |

When `privacyOptionsRequired` is true, offer an always-available privacy
settings button that presents the form again:

```java
if (Open4IDAds.privacyOptionsRequired(this)) {
    privacyButton.setVisibility(View.VISIBLE);
    privacyButton.setOnClickListener(v ->
            Open4IDAds.showPrivacyOptionsForm(this, null));
}
```

Publishing note: publish a privacy message for your AdMob app under
**Privacy & messaging** in the AdMob console, otherwise the UMP SDK answers
`not_required` and no form appears (see Google's "Troubleshoot consent
status").

## 6. Serve ads

### Banner

```java
Open4IDAdsBanner banner = new Open4IDAdsBanner(context);
frameLayout.addView(banner.view());
banner.load();
```

### Interstitial

```java
Open4IDAdsInterstitial interstitial = Open4IDAdsInterstitial.make();
interstitial.load(context, new Open4IDAdsInterstitial.Callback() {
    @Override public void onLoaded(@NonNull Open4IDAdsInterstitial ad) {
        ad.show(MyActivity.this);
    }
    @Override public void onError(@NonNull AdsException error) {
        // Load failures arrive here (ads.network), never as a crash.
    }
});
```

### Rewarded

```java
Open4IDAdsRewarded rewarded = Open4IDAdsRewarded.make();
rewarded.load(context, new Open4IDAdsRewarded.Callback() {
    @Override public void onLoaded(@NonNull Open4IDAdsRewarded ad) {
        ad.show(MyActivity.this);
    }
    @Override public void onReward(@NonNull String type, int amount) {
        // Grant the reward (for example coins) to the player.
    }
    @Override public void onError(@NonNull AdsException error) { }
});
```

## 7. Errors

| Code | Meaning | Typical handling |
|---|---|---|
| `ads.not_configured` | `configure` never completed | Call configure before any loader. |
| `ads.disabled` | Portal block disabled (or platform off) | Treat as "no ads", keep playing. |
| `ads.not_initialized` | `initialize` never completed | Call initialize before serving. |
| `ads.format_not_configured` | No unit id for that format | Serve a different format or none. |
| `ads.bootstrap.<code>` | Configuration request failed (code carried) | Retry next launch; never block gameplay. |
| `ads.network` | Transport / load failure | Retry next launch. |
| `ads.consent.update_failed` | UMP consent info update failed, no previous consent | Retry next launch; never block gameplay. |
| `ads.consent.form_failed` | Consent / privacy options form failed | Retry next launch. |
| `ads.consent.not_granted` | Consent completed without permission to request ads | Treat as "no ads" (respect the user's choice). |
| `ads.config.missing_app_id` | Manifest meta-data missing/malformed | Fix the manifest (section 3). |

## 8. Verifying on a device

1. **Emulator**: Google always serves test ads — no configuration needed.
2. **Real device**: run once; logcat prints the device hash. Add it to the
   Portal's test devices for the Android platform and save.
3. Confirm "Test Ad" labels on banner, interstitial, and rewarded formats.
4. Flip the Portal block off and confirm every entry point throws
   `AdsException.disabled` and no ad loads.

## 9. Notes

- The SDK never gates gameplay on ads: every failure is a typed exception
  the host catches.
- Revenue and impression reporting stays in the AdMob console; Open4ID does
  not collect ad metrics in this version.
- The Google Mobile Ads SDK handles its platform privacy requirements
  internally on Android; no extra host permission beyond what
  `play-services-ads` merges in.
