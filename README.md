# Siyaj

Android application built with React Native, TypeScript, and the React Native Community CLI. Stages 01–06 have implementations. The Android VPN filters DNS against four bundled lists and forwards allowed queries over DNS over HTTPS. A native floating companion reacts to risky DNS events. The React Native UI provides protection control, risk history, permissions, privacy information, and companion customization.

This is a React Native Community CLI project. Use `npm start` for Metro and `npm run android` for the app. Do not run `npx expo start` or install Expo into this project.

## Architecture

The React Native layer owns Home, History, and Settings. A native Android module owns the VPN service, DNS packet processing, domain classification, foreground notification, system overlay, and authoritative local risk and companion settings files. The service and overlay run independently of the React Native UI. When the UI opens, it reads the native data and mirrors it into AsyncStorage.

Source layout:

```text
App.tsx                           Home, History, and Settings UI
src/types.ts                      Typed Android bridge and data validation
src/storage.ts                    AsyncStorage mirrors
src/theme.ts                      Light and dark palettes
android/app/src/main/java/.../    VPN, DNS engine, overlay, native JSON storage, RN bridge
android/app/src/main/assets/      Licensed local domain lists
```

The VPN routes DNS traffic for its synthetic IPv4 and IPv6 DNS servers through the tunnel. It protects its upstream socket from looping into the VPN and forwards allowed queries to Cloudflare using DNS over HTTPS. The engine caches responses for up to 30 seconds, processes UDP DNS packets for both IP versions, and classifies domains by suffix. Adult, phishing, and malware matches return NXDOMAIN. Suspicious matches pass through and increment the warning count. Unknown domains pass through without a safe label. Temporary exceptions apply only to phishing and malware matches.

Home shows the most recent recorded risk. The companion appears over browsers and supported apps when a risky DNS request is detected, provided the user has granted the Android overlay permission. It is draggable, snaps to the nearest edge, collapses its card after 12 seconds, and disappears 40 seconds after the last risk request. Adult content shows a block warning and no bypass; phishing and malware show Leave website and Continue anyway. Continue anyway allows that domain for 10 minutes, and the user must reload the page. Suspicious domains show a warning and are forwarded normally. Safe or unknown domains do not trigger the overlay.

Risk events are written by the native service to an atomic JSON file in app private storage, even when the React Native UI is closed. Only adult, phishing, malware, and suspicious domains are recorded. Repeated events for the same domain and category within 60 seconds are collapsed, and the newest 300 records are kept. Each record has a category, domain, action, and timestamp. History supports category filtering, individual deletion, and clearing all records. AsyncStorage holds a UI mirror; edits go through the native store first.

Companion settings also live in app private native storage and are mirrored to AsyncStorage. Settings provide shield, bear, robot, cat, and ghost characters; a gallery image copied into persistent app storage; small, medium, and large sizes; left or right placement; animations; preview; and restore defaults. Changes refresh the actual system overlay while it is visible. The UI follows the device light or dark mode.

Settings also offers an English/Arabic switch. The choice is saved in both native preferences and AsyncStorage, so the React Native screens, foreground notification, and floating warnings use the selected language. Arabic uses right-to-left layout and the bundled IBM Plex Sans Arabic regular and bold fonts. The font's SIL Open Font License is in `android/app/src/main/assets/fonts/OFL-IBMPlexSansArabic.txt`.

DNS alone cannot tell when a browsing session ends, so the fallback timeout controls the companion's visibility. DNS over TCP, DNS inside apps using their own encrypted resolver, and Android Private DNS are not intercepted. Large DNS responses may exceed the VPN MTU. On-device checks cover ordinary UDP DNS and the overlay above Chrome, but the remaining edge cases need testing before production use.

The app now has a first-run setup explanation and separate controls for VPN, notification, overlay, and battery settings. VPN approval is required for DNS protection; notification permission is required for the ongoing notification to appear in the drawer on Android 13+, while the foreground service itself can run without it. Overlay permission is for the future floating companion. Battery exemption is optional. The app stores the user's desired protection state locally and attempts to restart after boot or package update if VPN permission remains valid. Android may deny a background start; setting this VPN as **Always-on VPN** in Android's VPN settings is the more reliable reboot option.

When the DNS reader or service startup fails, the app now closes the tunnel and shows a diagnostic error instead of leaving a connected VPN that cannot answer DNS. Underlying-network changes clear the DNS cache and connection pool.

## Bundled blocklists

Snapshots downloaded on 2026-11-27:

| Category | Source | License listed by project |
| --- | --- | --- |
| Adult | [Sinfonietta/hostfiles](https://github.com/Sinfonietta/hostfiles) | MIT |
| Phishing | [Phishing-Database/Phishing.Database](https://github.com/Phishing-Database/Phishing.Database) | MIT |
| Malware | [curbengh/urlhaus-filter](https://github.com/curbengh/urlhaus-filter) | MIT / CC0 according to project |
| Suspicious | [ShadowWhisperer/BlockLists](https://github.com/ShadowWhisperer/BlockLists) RAW/Typo | Unlicense |

The lists are bundled locally and are not updated automatically yet. Cloudflare is an external DNS resolver, which is necessary for forwarding allowed DNS queries; no application backend or account is used. Domain names in allowed queries are sent to that resolver.

## Dependencies selected in stage 01

| Package | Purpose | Android check |
| --- | --- | --- |
| React Native 0.88.1, React 19.3, TypeScript 6 | Native app and UI | Official Community CLI template; Android min SDK 24, compile SDK 37, target SDK 36 |
| `@react-native-async-storage/async-storage` 3.1.1 | Settings and bounded risk history | Maintainer documents RN 0.76+ and Android min SDK 24 |
| `react-native-safe-area-context` 5 | Screen insets | Android support |
| `react-native-image-picker` 8.3.0 | Gallery import | Maintainer documents Android and New Architecture support |
| `react-native-file-access` 4.0.4 | Copy imported image into persistent app storage | Version 4 documents RN 0.77+ and New Architecture support |

These packages are pinned in `package-lock.json`. React Navigation and `react-native-screens` were removed in stage 07 because the current three-tab UI does not import them. The stage 01 Android build check is recorded below. Android VPN and overlay packages found during research either lack the required local DNS filtering behavior or rely on a React Native runtime for overlay content. A focused Android module provides those system features.

The prompt asks for AsyncStorage and also says not to use SQLite. AsyncStorage's Android implementation uses SQLite internally. The app does not define or manage a SQL database, but the library's internal storage means a literal ban on SQLite is incompatible with the AsyncStorage requirement.

## Build and run

Install Node 22.13 or newer, Android Studio with Android SDK 37 and build tools 37, and a compatible JDK. React Native recommends JDK 17. Set `ANDROID_HOME` to the Android SDK directory and add `platform-tools` to `PATH`.

```powershell
npm ci
npm run typecheck
npm run lint
npm test -- --runInBand
npm start
```

In another terminal with an Android emulator or connected device:

```powershell
npm run android
```

On Windows, `npm run android` selects Android Studio's bundled JDK when `JAVA_HOME` is unset and locates the SDK under `%LOCALAPPDATA%`. The machine used for stage 01 otherwise picks up Java 8 from `PATH`, which cannot run this Gradle build. If PowerShell blocks `npm.ps1`, use `npm.cmd start` and `npm.cmd run android`, or set the execution policy for your user account to `RemoteSigned`.

Start the emulator from Android Studio first. In PowerShell, check it with `& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" devices`; it must list the emulator as `device`. If it says `unauthorized`, approve the debugging prompt on the emulator before running the Android command.

To build a debug APK:

```powershell
cd android
.\gradlew.bat assembleDebug
```

The output is `android/app/build/outputs/apk/debug/app-debug.apk`. Do not distribute the template release variant: it still uses the debug signing key.

To build an APK that includes the JavaScript bundle and runs without Metro:

```powershell
cd D:\dev\dnsapp
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
cd android
.\gradlew.bat :app:assembleRelease -PreactNativeArchitectures=arm64-v8a
```

The output is `android/app/build/outputs/apk/release/app-release.apk`. This project currently signs that variant with the debug key. It is suitable only for local testing, not distribution.

On Windows, a user profile with a space can make CMake invoke the NDK compiler as `CLANG_~1.EXE`. The resulting link step may omit the C++ runtime. If this happens, place a physical copy of NDK 27.1.12297006 in a path without spaces and add its path to the ignored `android/local.properties` file:

```properties
sdk.dir=C:/Users/<user>/AppData/Local/Android/Sdk
ndk.dir=D:/android-ndk-27.1.12297006
```

The machine used for stage 01 has that NDK copy at `D:/dev/android-ndk-27.1.12297006`. A symlink may resolve back to the path with spaces and leave the linker error in place.

## Stage 01 verification

- Node and npm: available.
- Android SDK platform 37: present on the development machine.
- Android build tools 37, NDK 27.1.12297006, Platform 35, and CMake 3.22.1: installed by Gradle during the first build.
- JDK 25: bundled with Android Studio and used for the successful build. React Native recommends JDK 17 for a standard development setup.
- `npm run typecheck`, `npm run lint`, and `npm test -- --runInBand`: passed.
- `assembleDebug -PreactNativeArchitectures=arm64-v8a`: passed. The debug APK was produced for arm64. Other ABIs were not built in this check.
- `adb devices`: no emulator or device connected, so the app has not had a runtime test.

## Stage 02 verification

- `npm run typecheck`, `npm run lint`, and `npm test -- --runInBand`: passed.
- `gradlew.bat :app:testDebugUnitTest -PreactNativeArchitectures=arm64-v8a`: passed DNS parser and IPv4 response tests.
- `gradlew.bat :app:assembleDebug -PreactNativeArchitectures=arm64-v8a`: passed. APK at `android/app/build/outputs/apk/debug/app-debug.apk`.
- The installed Pixel_6a emulator appears as `unauthorized` in ADB, so VPN activation, actual Android DNS blocking, foreground notification, and Cloudflare forwarding have not been runtime verified. Test these on a connected device before relying on protection.

## Stage 03 verification and current device finding

- `npm run typecheck`, `npm run lint`, `npm test -- --runInBand`, `assembleDebug`, and `testDebugUnitTest`: passed after the stage 03 changes.
- A connected Xiaomi phone showed that direct IP traffic worked while DNS failed under the stage 02 VPN. The old service's reader thread had stopped while Android still showed the VPN connected. Android's VPN file descriptor is non-blocking by default; the reader now explicitly requests blocking mode. Lifecycle cleanup prevents a stranded connection if the reader still fails, and diagnostic failures are exposed to the UI and Logcat.
- The fixed build was installed on the Xiaomi phone. With the VPN active, `google.com` and `iana.org` resolved and reached their IPs; `lechitax.com`, which is in the bundled adult list, returned `unknown host`, and the app's blocked counter increased to 1.
- After bringing the launcher to the front, `iana.org` still resolved; the `dns-vpn-reader` thread and foreground service notification remained active. Reboot restart, permission revocation, and network-change recovery have not yet been tested on-device.
- A standalone arm64 APK with the React Native bundle was built successfully. Android refused its first update attempt with `INSTALL_FAILED_USER_RESTRICTED`; installation requires the phone user's decision in the system installer.

## Stage 04 verification

- `npm run typecheck`, `npm run lint`, `npm test -- --runInBand`, `assembleDebug`, and `testDebugUnitTest`: passed.
- The connected Xiaomi phone had `SYSTEM_ALERT_WINDOW` allowed. A blocked adult domain returned `unknown host`, increased the blocked counter, and displayed a real Android overlay with no bypass button.
- A phishing-list domain displayed both Leave website and Continue anyway. A suspicious-list domain displayed a yellow warning. The overlay was captured above Chrome, with Chrome as the top activity.
- The overlay window disappeared after its fallback timeout. The user tapped Continue anyway on the phishing warning; repeating that DNS query left the blocked counter at 3 and did not show another block warning, confirming the temporary exception path. That test domain did not have a usable upstream DNS answer, so the test proves bypass of the local block rather than successful loading of that website.
- The user dragged the companion and tapped Leave website above Chrome. Android then showed the launcher, the overlay window was gone, and `google.com` still resolved through the active VPN.

## Stage 05 and 06 verification

- `npm.cmd run typecheck`, `npm.cmd run lint`, and `npm.cmd test -- --runInBand`: passed. ESLint reports one existing inline-style warning and no errors.
- `:app:assembleDebug -PreactNativeArchitectures=arm64-v8a` and `:app:testDebugUnitTest`: passed with Android Studio's bundled JDK.
- Metro produced the Android JavaScript bundle successfully.
- The debug APK contains the native history store and companion preferences; the debug UI loads from Metro. On the connected Xiaomi phone, Home, History, and Settings rendered. Selecting Bear persisted to `companion-settings.json`, appeared on Home, and changed the actual floating companion.
- With VPN protection enabled, `lechitax.com` returned `unknown host` and produced one `ADULT` / `blocked` event in native storage and History. Repeating the query within 60 seconds kept one event. `iana.org` resolved successfully and did not enter risk history.
- Gallery import, history deletion, and the remaining companion options still need on-device interaction checks.

## Stage 07 verification and optimization

- Removed unused React Navigation and `react-native-screens` packages. The arm64 standalone APK fell from 29,541,462 to 24,770,403 bytes (16.2%). The app still uses `react-native-safe-area-context`.
- UI status and history polling now stop when the React Native app is in the background and resume when it becomes active. DNS filtering remains in the Android foreground service. A full worker queue now rejects tasks explicitly so the `dropped` diagnostic counter can increase instead of silently discarding them.
- TypeScript, ESLint, Jest, and five Android DNS unit tests passed. The added unit test checks IPv6 DNS reply addresses, ports, and checksum. The debug and arm64 standalone APKs built successfully. The standalone APK contains `assets/index.android.bundle`, uses APK signature scheme v2, and is still signed with the development debug key.
- On the connected Xiaomi phone, a normal DNS lookup succeeded, adult/phishing/malware list domains were blocked, and a suspicious-list domain was recorded as warned. The local risk store showed the expected categories. With the UI closed, the VPN service continued to allow a normal DNS lookup and block a listed domain. The app opened after the debug update with existing history and custom companion image intact. Logcat showed no VPN, React Native JavaScript, or Android runtime errors during these checks.
- During a 20-second idle background sample with the VPN active, the process used 31 CPU ticks at 100 ticks/second (about 0.31 CPU seconds). Debug-build PSS varied from about 226 to 254 MB. The phone was charging over USB, so this sample does not establish battery drain or production memory use. A longer unplugged, profileable build run is still needed for a battery-life claim.
- Wi-Fi was toggled on and restored to its original off state; it did not connect to a network, so a true Wi-Fi/cellular handoff remains unverified. The phone's current network has no IPv6 route, so live IPv6 connectivity could not be checked; the IPv6 DNS packet test passed locally.
- Standalone arm64 test APK: `android/app/build/outputs/apk/release/app-release.apk` (24,770,403 bytes). It requires a separately owned release signing key before distribution.

## Known limits

DNS classification cannot see encrypted DNS inside browsers or apps, domains already resolved from cache, or the exact web page path. Android permits only one active VPN per profile. Android may stop the foreground service or hide the overlay under battery and window restrictions. The app must show these limits in its permission and privacy screens.

## References

- [React Native environment setup](https://reactnative.dev/docs/set-up-your-environment)
- [React Native Community CLI](https://github.com/react-native-community/cli)
- [AsyncStorage compatibility](https://react-native-async-storage.github.io/latest/)
- [Android VpnService](https://developer.android.com/reference/android/net/VpnService)
- [Android VpnService.Builder blocking mode](https://developer.android.com/reference/android/net/VpnService.Builder#setBlocking%28boolean%29)
- [Android VPN service lifecycle and Always-on](https://developer.android.com/develop/connectivity/vpn)
- [Android notification permission](https://developer.android.com/develop/ui/views/notifications/notification-permission)
- [Android application overlay](https://developer.android.com/reference/android/view/WindowManager.LayoutParams)
- [Android dumpsys memory and battery diagnostics](https://developer.android.com/tools/dumpsys)
- [React Native Android release signing](https://reactnative.dev/docs/signed-apk-android)

