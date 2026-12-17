# Publishing BurningDisk on Google Play

There are two editions built from the same code:

| | Full (`full`) | Google Play (`store`) |
|---|---|---|
| Package | `com.burningdisk.app` | `com.burningdisk.player` |
| Who it's for | You and friends (GitHub Releases) | Google Play |
| SNES emulator | Snes9x or bsnes (your choice) | bsnes only (Snes9x is non-commercial) |
| Hack catalog (Discover) | Yes | No |
| Box art downloads | Yes | No (no internet permission at all) |
| Game names on base ROMs | Yes | No |
| Signing | Shared debug key in the repo | Your private upload key |

Every build attaches `BurningDisk-Store-N.aab` (upload this to Play) and `BurningDisk-Store-N.apk` (to try the store edition yourself; it installs alongside the full one).

## 1. Make a private upload key (once)

On any computer with Java, or in Android Studio (Build → Generate Signed Bundle → Create new):

```
keytool -genkeypair -v -keystore upload.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
```

Keep `upload.jks` and its passwords somewhere safe and **never commit it**. If you lose it, Google can reset it, but it takes time.

## 2. Give it to GitHub (once)

Repo → Settings → Secrets and variables → Actions → New repository secret:

| Secret | Value |
|---|---|
| `UPLOAD_KEYSTORE_BASE64` | the file, base64-encoded (`base64 -w0 upload.jks` on Linux, `base64 -i upload.jks` on Mac) |
| `UPLOAD_KEYSTORE_PASSWORD` | keystore password |
| `UPLOAD_KEY_ALIAS` | `upload` |
| `UPLOAD_KEY_PASSWORD` | key password |

From then on, builds on `main` sign the store edition with this key. Pull-request builds don't get secrets and fall back to the debug key; those can't be uploaded to Play.

## 3. Play Console

1. Create a developer account at https://play.google.com/console ($25 one-time). Google verifies your identity.
2. Create an app: name **BurningDisk**, free, Game.
3. Turn on **Play App Signing** (default) and upload the `.aab`.
4. **New personal accounts:** run a **closed test with at least 12 testers for 14 days in a row** before you can apply for production. Testers must join through the Play link and install from Play.
5. Fill in:
   - **Privacy policy URL:** `https://github.com/willkonradd-wq/burningdisk/blob/main/docs/privacy-policy.md`
   - **Data safety:** collected (by Google's Cast SDK, not by you): **App activity → App interactions** and **App info and performance → Diagnostics**; purpose **Analytics**; not shared; encrypted in transit; can't be deleted on request (it's anonymous and short-lived); collection is required for casting. Everything else: not collected. Casting, the TV-browser screen and friends' controllers stay on the local network. See https://developers.google.com/cast/docs/android_sender/data_disclosure
   - **Ads:** no. **Target audience:** 13+ (or 18+ to be safe). **Content rating:** answer the questionnaire (no violence etc. in the app itself).

## 4. Store listing: keep it clean

Emulators get removed for using other companies' names and art. In the listing, screenshots and icon:

- Don't mention or show Nintendo, Sony, PlayStation, Game Boy, Pokémon, Zelda, Mario or any game's title or artwork.
- Say what it is generically: "Retro game emulator front end for your own legally obtained game backups and homebrew".
- Screenshots: use free homebrew games only (e.g. from https://itch.io homebrew), the home screen, settings and the layout editor.
- Include: "BurningDisk does not include any games. You must own the games you play."

Suggested short description (80 chars max):

> Retro emulator with custom layouts, skins, save tools and a patcher. No games.

## 5. Licences

The Play edition contains GPL code (LibretroDroid, bsnes, mGBA under MPL-2.0, and others), so the full source must stay public: this repo covers that. Don't add Snes9x or any other non-commercial core to the `store` edition.

_This is practical guidance, not legal advice._
