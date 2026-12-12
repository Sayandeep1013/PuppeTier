<p align="center">
  <img src="docs/images/banner.png" alt="PuppeTier: your phone is the presentation remote" width="100%">
</p>

<p align="center">
  <a href="https://github.com/Sayandeep1013/PuppeTier/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/Sayandeep1013/PuppeTier?style=for-the-badge&color=4F46E5&label=download"></a>
  <img alt="Android 8+" src="https://img.shields.io/badge/Android-8%2B-6CDBAC?style=for-the-badge&logo=android&logoColor=white">
  <img alt="Windows 10/11" src="https://img.shields.io/badge/Windows-10%20%7C%2011-F9BD22?style=for-the-badge&logo=windows11&logoColor=white">
  <a href="https://github.com/Sayandeep1013/PuppeTier/actions"><img alt="Builds" src="https://img.shields.io/github/actions/workflow/status/Sayandeep1013/PuppeTier/android.yml?branch=main&style=for-the-badge&label=build"></a>
</p>

**PuppeTier** turns your Android phone into a presentation remote for your Windows laptop. You present from the laptop as usual, on the TV or projector. The phone shows the current slide, your notes and what's coming next, and its big **NEXT** button moves the show.

It connects over **Bluetooth**, with no pairing. No Bluetooth on the laptop? The **same Wi-Fi, a hotspot or a USB cable** works too. Open both apps, tap your laptop's name, and you're presenting.

### On the phone

<table>
  <tr>
    <td width="25%" align="center"><img src="docs/images/android-home.png" alt="Phone: home screen, a laptop nearby"></td>
    <td width="25%" align="center"><img src="docs/images/android-remote-ready.png" alt="Phone: deck open, ready to start"></td>
    <td width="25%" align="center"><img src="docs/images/android-remote-live.png" alt="Phone: presenting live"></td>
    <td width="25%" align="center"><img src="docs/images/android-wifi.png" alt="Phone: connecting over Wi-Fi, a hotspot or a USB cable"></td>
  </tr>
  <tr>
    <td align="center"><sub><b>Find your laptop.</b><br>Every phone and laptop gets a friendly name and colour.</sub></td>
    <td align="center"><sub><b>Get ready.</b><br>Your deck, the first slide and one button to start.</sub></td>
    <td align="center"><sub><b>Present.</b><br>Big NEXT and BACK, the slide on the big screen, what's next and a talk timer.</sub></td>
    <td align="center"><sub><b>Stay up to date.</b><br>Updates download and install inside the app.</sub></td>
  </tr>
</table>

### On the laptop

<table>
  <tr>
    <td width="42%" align="center"><img src="docs/images/windows.png" alt="Laptop: PuppeTier for Windows, with every way to connect a phone"></td>
    <td width="58%">

**PuppeTier for Windows** is one small app that waits in the tray.

- Shows the laptop's name, so you know which one you're connecting to.
- **Ways to connect**, right at the top: Bluetooth, the same Wi-Fi, a hotspot or a USB cable, with steps and buttons that open the right Windows settings.
- **Status:** what it's driving right now, e.g. *LibreOffice Impress · slide 2 of 6*.
- **Phones:** every phone you allowed. **Forget** or **Unblock** any time.
- **Start with Windows**, and **keep running** when you close the window.
- **Updates** install themselves: signed, checked, restarted in seconds.

    </td>
  </tr>
</table>

<sub>Real screenshots: a Nothing Phone (Android 17) controlling LibreOffice Impress on a Windows 11 laptop.</sub>

## Download

| | Phone | Laptop |
|---|---|---|
| **Get it** | [**PuppeTier-Android.apk**](https://github.com/Sayandeep1013/PuppeTier/releases/latest/download/PuppeTier-Android.apk) (Google Play coming soon) | [**PuppeTier.exe**](https://github.com/Sayandeep1013/PuppeTier/releases/latest/download/PuppeTier.exe) |
| **Needs** | Android 8 or newer | Windows 10 or 11, with Bluetooth or a network the phone can share (Wi-Fi, hotspot, USB cable) |
| **Install** | Open the file. Allow *Install unknown apps* once if Android asks. | Nothing to install: double-click it. It's one file. |
| **Updates** | Inside the app: tap **Update** when it offers one. | Inside the app: click **Update**, it restarts itself. |

📖 **[User guide](docs/GUIDE.md)**: every screen and button, updates, and fixes for common problems.<br>
🧪 **Testing for us?** Follow the **[test checklist](docs/TESTING.md)** (about 30 minutes), then send a [test report](https://github.com/Sayandeep1013/PuppeTier/issues/new/choose).

> **"Windows protected your PC"?** On the very first run, click **More info → Run anyway**. The app is signed with our own certificate, which Windows doesn't know yet. Updates after that install from inside the app. No *Run anyway*, or a Samsung phone that won't install the app? See [problems and fixes](docs/GUIDE.md#9-problems-and-fixes).

## How it works

1. **Laptop:** run `PuppeTier.exe`. It gets a friendly name like **Orange Guava** and waits in the tray.
2. **Phone:** open PuppeTier. *Orange Guava* appears under **Laptops nearby**. Tap it.
3. **First time only:** the laptop asks *"Jade Peach wants to control your slides"*. Click **Allow**.
4. Open your deck and tap **Start slideshow** on the phone. From then on the phone reconnects by itself.

```
 PuppeTier on your phone ── Bluetooth, Wi-Fi, hotspot or USB ──▶ PuppeTier on your laptop ──▶ PowerPoint · Impress · browser
                                                                                                      │
                                                                                                      └─ HDMI / cast ──▶ TV or projector
```

## Ways to connect

| Your situation | Use | You get |
|---|---|---|
| Laptop with Bluetooth | **Bluetooth**. Tap the laptop's name. | Everything |
| PC without Bluetooth, or Bluetooth won't connect | **The same Wi-Fi, a hotspot or a USB cable** | Everything |
| Computer **without PuppeTier**: someone else's, a Mac, a Chromebook | **Bluetooth keyboard mode** (the computer needs Bluetooth, the phone Android 9+) | Next, back, blank, go to slide. No pictures or notes. |
| Computer without PuppeTier **and** without Bluetooth | Not possible: run PuppeTier on it first | |

More in the guide: [connecting](docs/GUIDE.md#3-connect-for-the-first-time) and [questions and answers](docs/GUIDE.md#11-can-i-questions-and-answers).

## What you can do

| On the laptop | On the phone |
|---|---|
| **PowerPoint** or **LibreOffice Impress** | Start and end the slideshow · the slide picture, number and title · speaker notes · *Next press shows* (the next slide or animation) · a slide strip: tap to preview, tap again to show everyone · blank the screen · talk timer |
| **Anything else**: Google Slides, Canva, PDF viewers, Keynote on the web | NEXT and BACK are sent as arrow keys to the app in front. The phone shows which app that is. |
| **A laptop without PuppeTier** | *Laptop without PuppeTier?* turns the phone into a Bluetooth keyboard for next and back (one-time pairing). The computer needs Bluetooth. |

The little things:
- **Volume down = next, volume up = back**, so you can press without looking.
- The buttons react the moment your finger touches them, and the phone buzzes so you know it worked.
- Walk out of range and back: it reconnects by itself, over Wi-Fi if you allowed that too.
- Only phones you **Allow** on the laptop can control it, and you can **Forget** them any time.
- Each device has a two-word name and its own colour, so you always know which laptop you're driving.

## Privacy

No account, no ads, no tracking. Slides, notes and pictures go straight from your laptop to your phone, over Bluetooth or your own network. The phone never sees your window titles, only the app's name. The only internet use is the update check. See the full [privacy policy](docs/PRIVACY.md).

## For developers

| Folder | What's inside |
|---|---|
| [`android/`](android) | **PuppeTier for Android**: Kotlin, Jetpack Compose, Material 3 Expressive. `github` and `play` flavours: the first updates itself from GitHub Releases, the second through Google Play. |
| [`windows/PPTier/`](windows/PPTier) | **PuppeTier for Windows**: .NET 10, WPF with [WPF-UI](https://github.com/lepoco/wpfui) (Fluent). Bluetooth LE GATT server, encrypted Wi-Fi link, PowerPoint (COM) and LibreOffice Impress (UNO) control, keys mode, signed self-updater. |
| [`laptop/`](laptop) | The older Wi-Fi helper (`node server.js`) with interactive web slides. On the phone: *Wi-Fi, hotspot or USB cable* → *Older Wi-Fi helper (advanced)*. |
| [`tools/link-test/`](tools/link-test) | A pretend phone and a pretend laptop for testing the Wi-Fi link without the other half. |
| [`docs/`](docs) | [User guide](docs/GUIDE.md) · [Test checklist](docs/TESTING.md) · [Releasing](docs/RELEASING.md) · [Play Store listing](docs/store/play-listing.md) · [Later](docs/LATER.md) · [Ideas](docs/ideas) · [design specs](docs/specs) |

**Builds run on GitHub Actions**, so nothing heavy runs locally:
- Every push to `main` builds the APK, the Play bundle and the exe.
- [Try on other devices](.github/workflows/devices.yml) runs the phone app on emulators from Android 8 to 16 and the laptop app on other Windows versions, and connects them over the network link.
- Pushing a tag `vX.Y.Z` makes a signed [release](docs/RELEASING.md).

**The Bluetooth link:**
- One GATT service, `6b1f0001-5d2a-4a5e-9e3c-707074696572`, with three characteristics: info, command and events.
- Messages are small JSON frames, split into 179-byte pieces.
- The laptop approves each phone once.

**The Wi-Fi link:** the laptop announces itself on the local network and calls the phone when asked, so Windows never needs a firewall rule. Everything is encrypted, and both screens show a 4-digit code the first time. Details: [docs/specs/wifi-link.md](docs/specs/wifi-link.md).
