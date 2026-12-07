# Later

Things we decided to do after the first round of testing with friends.

## Code-sign the Windows app
Today `PuppeTier.exe` isn't signed, so the first time it runs Windows shows
**"Windows protected your PC"**. People have to click **More info → Run anyway**.

- Options:
  - A code-signing certificate (an OV certificate costs roughly $100–300 a year).
  - Azure Trusted Signing (about $10 a month).
  - Publishing through the Microsoft Store.
- When it's done, sign it in the *Build Windows app* workflow (`signtool sign`), so every build is signed.

## Public downloads for non-technical people
The GitHub repo is private, so friends can't download builds themselves.

- **Simplest:** make the repo public and add a *Release* workflow that attaches `PuppeTier.exe` and `PuppeTier-Android.apk` to a GitHub Release. People then get one link per app.
- **Or:** a small download page (e.g. GitHub Pages) with two big buttons. The laptop app could also show a QR code for the phone download.
- **Later:** Google Play (one-time $25) so the phone app updates itself.

## Real PowerPoint test
Tested so far with LibreOffice Impress, plus keys mode in a browser. Still to try PowerPoint on a laptop that has it:

- Slide pictures.
- Notes.
- Animation steps.
- Start from the current slide.

## Smaller items
- Remove the leftover debug log lines in the phone's Bluetooth link (`op start`, `subscribe`).
- LibreOffice can't report animation steps, so "Next press shows" names the next slide only.
- The laptop window's switches still use the Windows accent colour (cyan) instead of the laptop's colour. WPF-UI resets it; needs a closer look.
- macOS laptop app.
