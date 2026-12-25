# Links of shared favorites

"Share favorites" in the list of favorites, in the Android app and in the web app, makes a link such as

```
https://cloudbasepredictor.github.io/CloudbasePredictor/favorites/#1~47.6634,11.5233,Brauneck~46.9792,8.2555,Pilatus+Kulm~n2
```

The format is `FavoritesShareLink` in `shared/src/commonMain/kotlin/com/cloudbasepredictor/model/`. The
places stand after `#`, which a browser never sends to a server; GitHub Pages only sees a request for
`/CloudbasePredictor/favorites/`. The last field is `n` and the number of places: a link that a messenger cut
short is rejected as a whole instead of adding only part of it. Letters of other scripts stay as they
are in the link, which keeps it short enough for a QR code of about 20 places in every language.

## Where a link opens

- **Web app.** `webApp/src/wasmJsMain/resources/favorites/index.html` forwards to
  `../#/map?favorites=<places>`. The web app asks before it adds the places and then takes them out of
  the address. On an Android phone it also offers "Open in the Android app": an `intent:` link that
  Chrome hands to the installed app, or that opens the app's page when the app is missing.
- **Android app.** `MainActivity` has an intent filter for
  `https://cloudbasepredictor.github.io/CloudbasePredictor/favorites…` with `android:autoVerify="true"`.
  Android only opens such a link in the app without asking once the domain names the app's signing keys.

## What the domain needs

Android checks `https://cloudbasepredictor.github.io/.well-known/assetlinks.json`, at the root of the
domain. The project's site is served from `/CloudbasePredictor/`, so that file cannot come from this
repository. It lives in the public repository
[CloudbasePredictor/cloudbasepredictor.github.io](https://github.com/CloudbasePredictor/cloudbasepredictor.github.io)
as `site/.well-known/assetlinks.json`, next to `site/.nojekyll` (Jekyll would leave out a folder that
starts with a dot), and its `pages.yml` workflow deploys `site/` from `master`. The file names the
SHA-256 fingerprints, upper case with colons, of
- the release signing certificate (`RELEASE_CERT_SHA256` in [RELEASE.md](../RELEASE.md);
  `keytool -list -v -keystore release.keystore -alias cloudbase`, the `SHA256:` line), and
- the certificate that F-Droid signs its build with (`apksigner verify --print-certs` on the F-Droid APK).

A new signing key, such as the Play app signing key with Google Play App Signing (Play Console, App
integrity), has to be added there before builds signed with it open links directly.

The file must be served as `application/json` without a redirect, which GitHub Pages does. Check it with

```bash
curl -sI https://cloudbasepredictor.github.io/.well-known/assetlinks.json
adb shell pm verify-app-links --re-verify com.cloudbasepredictor
adb shell pm get-app-links com.cloudbasepredictor
```

Android verifies the domain when the app is installed or updated. An install from before the file
existed verifies only after the next update, or after `pm verify-app-links --re-verify`. Until then,
a link opens in the browser and the web app offers the Android app.
