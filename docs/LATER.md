# Later

What's next, most important first. Up to date as of version 1.1.1 (12 December 2026).

## Next: results from testers
Testers follow [TESTING.md](TESTING.md) and send a report. Fix what they find, then release.

Checked by hand for 1.1.1 (Nothing phone with Android 17, Windows 11, LibreOffice): first connection, the same Wi-Fi, Bluetooth, USB cable, switching between Wi-Fi and Bluetooth, and every remote button.

**Not checked by hand yet:**
- Real PowerPoint: see below. This is the biggest gap.
- The phone's hotspot and the laptop's hotspot.
- The Bluetooth keyboard way.
- Any other phone brand. Samsung and Xiaomi matter most.
- Android 9: the automatic test only checks that the app opens.

## Real PowerPoint test
Tested so far with LibreOffice Impress, plus keys mode in a browser. Still to try PowerPoint on a laptop that has it:

- Slide pictures.
- Notes.
- Animation steps.
- Start from the current slide.

## Code-signing the Windows app with a trusted certificate
`PuppeTier.exe` is signed with our own free certificate. The in-app updater checks it, so updates install silently. But Windows doesn't know the certificate, so a **first** download still shows **"Windows protected your PC" → More info → Run anyway**.

- To remove that warning, sign with a certificate Windows trusts:
  - **Azure Trusted Signing** (about $10/month, needs identity verification). Best fit: it signs in GitHub Actions.
  - An OV certificate (roughly $100–300/year, on a hardware token).
  - The Microsoft Store.
- When switching, ship one bridge release whose updater accepts both certificates. Today it only accepts the same certificate thumbprint.

## Google Play
Everything is ready in [store/play-listing.md](store/play-listing.md): listing text, graphics, data safety and the Play bundle from each release. Still to do by you:
- Create the developer account (US$25).
- Upload the bundle.
- Run the 12-tester / 14-day closed test.
- Add phone screenshots.

## GitHub social preview
Upload `docs/images/banner.png` under Settings → General → Social preview, so shared links show the banner. This can only be done in the browser.

## Google developer verification
Google now asks Android developers to register, even for apps outside the Play Store. It started on 30 September 2026 in Brazil, Indonesia, Singapore and Thailand, and is planned for everywhere in 2027. Unregistered apps become harder to install there. Register before then, with the same identity as the Play account: https://developer.android.com/developer-verification

## Encrypt the Bluetooth link
The Wi-Fi link is encrypted and proves who's calling. Bluetooth isn't and doesn't, so someone nearby with the right equipment could read notes or copy a phone's id. Using the same handshake over Bluetooth would fix that, but both apps need to keep talking to 1.0.

## Smaller items
- iPhone: no app. A simple web page served by the laptop app could give Next and Back.
- LibreOffice can't report animation steps, so "Next press shows" names the next slide only.
- Over a USB cable the phone shows a Wi-Fi sign and says *Connected over Wi-Fi*. It should say *USB cable*.
- macOS laptop app.
- Full PC remote (trackpad, keyboard, media keys, laser pointer): see [ideas/remote-pc-control.md](ideas/remote-pc-control.md).
