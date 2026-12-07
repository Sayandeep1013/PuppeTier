# Releasing a new version

## How updates reach people
| Who | Gets updates from | How |
|---|---|---|
| Laptop app (`PuppeTier.exe`) | GitHub Releases | The app checks on start and every 6 hours. **Update** downloads the new exe, checks that it's signed with the same PuppeTier certificate, swaps it in and restarts. |
| Phone, installed from GitHub (`PuppeTier-Android.apk`) | GitHub Releases | The app checks on launch. **Update** downloads the APK inside the app; Android asks once to confirm the install. |
| Phone, installed from Google Play | Google Play | Play's in-app update: the app downloads it in the background and offers **Restart to update**. |

## Publish a version
1. Write `docs/release-notes/v1.2.0.md` (copy the last one). Start it with **a one-line summary and up to three short bullets, in plain words, before any heading**. The apps show exactly that part on their update cards. The rest (tables, headings, links) is for the release page only.
2. Tag and push:
   ```
   git tag v1.2.0
   git push origin v1.2.0
   ```
3. GitHub Actions → **Release** builds and signs both apps (versionName 1.2.0, versionCode 10200) and creates the GitHub Release with:
   - `PuppeTier.exe`: the laptop app
   - `PuppeTier-Android.apk`: the phone app outside Play
   - `PuppeTier-Play.aab`: upload this to Play Console
4. Within 6 hours, every open laptop app and GitHub phone app offers the update.

Versions must always go up. Tags look like `v1.2.0`, with no letters after the numbers.

## Signing keys (keep them safe)
They live **outside the repo** in `D:\Projects\PuppeTier-signing-keys\` (passwords in `README-KEEP-SAFE.txt`). Back that folder up somewhere safe, e.g. a USB stick plus a password manager.

| Key | Used for | If it's lost |
|---|---|---|
| `windows-codesign.pfx` (self-signed, 10 years) | Signing `PuppeTier.exe`. The updater only accepts exes signed with this same certificate. | Existing laptops can't auto-update any more; people must download the new exe by hand once. |
| `android-upload.p12` (alias `upload`) | Signing the APK and the Play bundle | GitHub APK users must uninstall and reinstall. On Play, Google support can reset the upload key. |

GitHub Actions reads them from these repository secrets (Settings → Secrets and variables → Actions):
`WINDOWS_PFX_B64`, `WINDOWS_PFX_PASSWORD`, `ANDROID_KEYSTORE_B64`, `ANDROID_KEYSTORE_PASSWORD`.
To set them again from the keys folder:
```
bash D:/Projects/PuppeTier-signing-keys/upload-secrets.sh
```

## About the Windows warning
The certificate is self-signed (free). The updater can prove an update really comes from us, but Windows doesn't know our certificate, so the **first** download still shows *"Windows protected your PC" → More info → Run anyway*. Later updates install from inside the app without that screen.

To remove the warning for new users too, use a certificate Windows trusts, e.g. Azure Trusted Signing (about $10/month, needs identity verification). See [LATER.md](LATER.md). Switching certificates needs one bridge release that trusts both.
