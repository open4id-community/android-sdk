# Open4ID Ads SDK for Android — User Guide

Step-by-step integration for AdMob ads in an Open4ID-powered Android game.

## Contents

1. [Configure AdMob in the Publisher Portal](#1-configure-admob-in-the-publisher-portal)
2. [Add the dependency](#2-add-the-dependency)
3. [Declare the AdMob app ID in your manifest](#3-declare-the-admob-app-id-in-your-manifest)
4. [Configure and initialize](#4-configure-and-initialize)
5. [Serve ads](#5-serve-ads)
6. [Errors](#6-errors)
7. [Verifying on a device](#7-verifying-on-a-device)
8. [Notes](#8-notes)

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
    implementation 'com.open4id:open4id-ads-sdk:0.1.0'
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
    public void setup(android.content.Context context) {
        new Thread(() -> {
            try {
                // Loads the application's ads configuration and applies it.
                Open4IDAds.configure(
                        "app_…",             // Open4ID application id
                        "production",        // development | sandbox | production
                        "sdk_pk_…",          // the app's public SDK key
                        context.getPackageName());
                ((android.app.Activity) context).runOnUiThread(
                        () -> Open4IDAds.initialize(context, null));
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
Open4IDAds.initialize(context, null);
```

`initialize` is safe to call on the main thread; pass an
`Open4IDAds.InitializeListener` to be notified once Google Mobile Ads is
ready.

## 5. Serve ads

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

## 6. Errors

| Code | Meaning | Typical handling |
|---|---|---|
| `ads.not_configured` | `configure` never completed | Call configure before any loader. |
| `ads.disabled` | Portal block disabled (or platform off) | Treat as "no ads", keep playing. |
| `ads.not_initialized` | `initialize` never completed | Call initialize before serving. |
| `ads.format_not_configured` | No unit id for that format | Serve a different format or none. |
| `ads.bootstrap.<code>` | Configuration request failed (code carried) | Retry next launch; never block gameplay. |
| `ads.network` | Transport / load failure | Retry next launch. |
| `ads.config.missing_app_id` | Manifest meta-data missing/malformed | Fix the manifest (section 3). |

## 7. Verifying on a device

1. **Emulator**: Google always serves test ads — no configuration needed.
2. **Real device**: run once; logcat prints the device hash. Add it to the
   Portal's test devices for the Android platform and save.
3. Confirm "Test Ad" labels on banner, interstitial, and rewarded formats.
4. Flip the Portal block off and confirm every entry point throws
   `AdsException.disabled` and no ad loads.

## 8. Notes

- The SDK never gates gameplay on ads: every failure is a typed exception
  the host catches.
- Revenue and impression reporting stays in the AdMob console; Open4ID does
  not collect ad metrics in this version.
- The Google Mobile Ads SDK handles its platform privacy requirements
  internally on Android; no extra host permission beyond what
  `play-services-ads` merges in.
