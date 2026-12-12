# Later

Things we decided to do after the first round of testing with friends.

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

## Real PowerPoint test
Tested so far with LibreOffice Impress, plus keys mode in a browser. Still to try PowerPoint on a laptop that has it:

- Slide pictures.
- Notes.
- Animation steps.
- Start from the current slide.

## Google developer verification
Google now asks Android developers to register, even for apps outside the Play Store. It started on 30 September 2026 in Brazil, Indonesia, Singapore and Thailand, and is planned for everywhere in 2027. Unregistered apps become harder to install there. Register before then, with the same identity as the Play account: https://developer.android.com/developer-verification

## Encrypt the Bluetooth link
The Wi-Fi link is encrypted and proves who's calling. Bluetooth isn't and doesn't, so someone nearby with the right equipment could read notes or copy a phone's id. Using the same handshake over Bluetooth would fix that, but both apps need to keep talking to 1.0.

## Smaller items
- iPhone: no app. A simple web page served by the laptop app could give Next and Back.
- LibreOffice can't report animation steps, so "Next press shows" names the next slide only.
- macOS laptop app.
