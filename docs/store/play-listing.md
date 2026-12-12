# Google Play listing

Everything to paste into Play Console. The graphics are in this folder.

## App details
- **App name** (max 30): `PuppeTier: Presentation Remote`
- **Short description** (max 80): `Your phone is the slide clicker. Bluetooth, Wi-Fi or USB. No pairing.`
- **Category:** Productivity
- **Tags:** Presentation, Remote control, Productivity tools
- **Contact email:** your developer email (required by Play; it's shown on the listing)
- **Privacy policy URL:** `https://github.com/Sayandeep1013/PuppeTier/blob/main/docs/PRIVACY.md`

## Full description (max 4000)

```
Present from your laptop as usual. Your phone becomes the remote.

PuppeTier turns your Android phone into a presentation remote for your Windows laptop. It connects over Bluetooth with no pairing, or over the same Wi-Fi, a hotspot or a USB cable. Install the free PuppeTier app on your laptop, open both apps, tap your laptop's name, and you're ready.

WITH POWERPOINT OR LIBREOFFICE IMPRESS
• Start the slideshow from your phone
• See the current slide, its number and your speaker notes
• See what the next press will show: the next slide or the next animation
• Jump to any slide: tap to preview it on your phone, tap again to show it to everyone
• Blank the big screen with one tap, and bring it back
• A talk timer, so you know how long you've been speaking

WITH EVERYTHING ELSE
Google Slides, Canva, PDFs, Keynote on the web: NEXT and BACK are sent as arrow keys to the app you're presenting from.

MADE FOR THE STAGE
• Huge NEXT and BACK buttons that react the moment you touch them
• Volume keys work as next and back, so you can press without looking
• Reconnects by itself if you walk out of range
• Each phone and laptop gets a friendly name like "Jade Peach" or "Orange Guava", so you always know which one you're controlling
• Only phones you allow on the laptop can control it

NO LAPTOP APP?
PuppeTier can also act as a Bluetooth keyboard for next and back on any computer with Bluetooth (one-time pairing).

PRIVATE BY DESIGN
No account, no ads, no tracking. Your slides go straight from your laptop to your phone over Bluetooth or your own network, and nowhere else.

Get the free laptop app: https://github.com/Sayandeep1013/PuppeTier/releases/latest
```

## Graphics
| Asset | File | Size |
|---|---|---|
| App icon | `play-icon-512.png` | 512×512 |
| Feature graphic | `feature-graphic.png` | 1024×500 |
| Phone screenshots (2–8) | `../images/android-*.png` | phone screenshots, 9:16–9:19.5 |

## App content answers
- **Ads:** No ads.
- **App access:** All functionality is available without special access. Note for reviewers: the remote needs the free Windows app from the GitHub link above.
- **Content rating:** Utility/productivity, no user-generated content, no violence → *Everyone*.
- **Target audience:** 18+ (simplest; the app isn't designed for children).
- **Data safety:**
  - Does your app collect or share user data? **No.**
  - Is data encrypted in transit? Not applicable (no data collected). Traffic goes only to the user's own laptop: over Bluetooth LE, or encrypted over the local network.
  - Can users request deletion? Not applicable: nothing is collected.
- **Permissions declaration:** `BLUETOOTH_SCAN` / `BLUETOOTH_CONNECT` (find and talk to the user's laptop; `neverForLocation`), `BLUETOOTH_ADVERTISE` (Bluetooth keyboard mode), `ACCESS_LOCAL_NETWORK` (Android 17+: find the laptop on the same Wi-Fi, hotspot or USB cable), `ACCESS_FINE_LOCATION` up to Android 11 only (required there for Bluetooth scans). The Play build doesn't contain `REQUEST_INSTALL_PACKAGES`.
- **Government / financial / health features:** none.

## First upload
1. Create a Google Play developer account (one-time US$25, identity verification).
2. **Create app** → name above → App, Free.
3. **App signing:** choose *Let Google manage and protect your app signing key*. The `PuppeTier-Play.aab` from a GitHub Release is signed with our **upload key** (`D:\Projects\PuppeTier-signing-keys\android-upload.p12`); Google re-signs it for users.
4. Fill in the store listing, app content and data safety from this page.
5. **Testing → Internal testing:** upload `PuppeTier-Play.aab` and add your friends' Gmail addresses. Then use closed testing. New personal accounts need **12 testers for 14 days** before they can publish to production.
6. **Production:** promote the tested release.

Each new version: push a tag (see [RELEASING.md](../RELEASING.md)) and upload the new `.aab` from the Release.
