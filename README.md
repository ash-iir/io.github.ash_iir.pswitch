# PSwitch

An LSPosed / Vector module that changes which logged-in Google account Google Play uses
for **in-app purchases and billing**, not only the account shown in the Play Store UI.

The companion app lists the Google accounts available to Play Store and lets you pick
one with a tap. No root is needed: the selected account is stored in the app's own
preferences and shared with the hook through a small exported `ContentProvider`; a
broadcast applies changes instantly to a running Play Store process.

## Details

- Application ID: `io.github.ash_iir.pswitch`
- Scope: `com.android.vending` (Google Play Store)
- Xposed API: 102 (modern libxposed API, no legacy `de.robv` bridge)
- Android: 8.0 (API 26) or newer

## Compatible Play Store version

> **Required: Google Play Store 54.3.07** (build `1022292552`, released 2026-11-18).
> Android 14+ variant: `54.3.07-34 [0] [PR] 1022292552`, versionCode `85430740`.

The hooks target obfuscated Play Store classes (`poc`, `wfm`, `szf`, `sky`, `sxk`, `tct`).
Those names change with every Play Store build, so PSwitch works only on 54.3.07.
Play Store 55.x and the factory 52.1.26 do **not** match: the hooks never install and the
account does not switch. The PSwitch app shows your installed Play Store version and whether
it is compatible.

### Does the module downgrade Play Store by itself?

No. The module never installs anything on its own. The downgrade happens only when you tap
**Install compatible Play Store (root)** in the PSwitch app.

### Root access

- **Switching accounts:** no root needed, only LSPosed / Vector with Play Store in scope.
- **Install compatible Play Store button:** **root required** (KernelSU / Magisk / APatch).
  Grant PSwitch root the first time you tap it. The button downloads the unmodified,
  Google-signed 54.3.07-34 APK from this repo's `play-54.3.07` branch, checks its SHA-256
  (`b3ff9713028d7c9a9a9a2ed04f639c207f15e7eb05b1e1d5b157714f687dd7bc`), installs it with
  `pm install -r -d` (fallback: `pm uninstall-system-updates` + install) and starts Play Store.
- **Without root:** install Play Store 54.3.07 yourself (downgrading usually needs
  `adb install -r -d` or uninstalling Play Store updates first).
- The bundled APK is the Android 14+ variant. Older Android versions need the matching
  54.3.07 variant installed manually.

### Self-update guard

While the module is enabled, it refuses install sessions Play Store opens for its own
package, so Play Store cannot silently update itself past 54.3.07. Updates of other apps
are untouched.

## Install

1. Install the APK from this repository's Releases.
2. Enable **PSwitch** in LSPosed / Vector and limit its scope to **Google Play Store**.
3. Force-stop Google Play Store once.
4. Open PSwitch and tap the account you want for purchases. Confirm in the purchase
   sheet. Switching later needs no restart.
5. Use **Reset** to return to the Play Store default account.

## Privacy

The account list and the chosen account stay on the device. Nothing is uploaded. The
`INTERNET` permission is used only by the root button to download the compatible Play
Store APK from GitHub.

## Build

`build.sh` uses `aapt2`, `javac`, D8 and `jarsigner` directly (no Gradle). It downloads
the compile-only `libxposed:api:102.0.0` classes automatically:

```sh
bash build.sh                 # Termux on the phone
TOOLS=/path/to/tools bash build-sandbox.sh   # Linux, see the script header
```

The signed APK is written to `PSwitch.apk`. Signing is done with `apksigner` **after**
`zipalign` so `resources.arsc` stays 4-byte aligned (required by Android 11+ / targetSdk 30+).
You still need `aapt2`, an Android `android.jar`, D8/R8 and `zipalign` available in your
`PATH`; adjust the tool paths in `build.sh` for your environment.

## Disclaimer

Unofficial module, not affiliated with Google. Use only on devices and accounts you own.
