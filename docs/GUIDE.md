# PuppeTier user guide

PuppeTier turns your Android phone into a remote for presentations on your Windows laptop. It has two parts:
- **PuppeTier for Windows** runs on the laptop that shows the slides on the TV or projector.
- **PuppeTier for Android** is the remote in your hand.

They talk over Bluetooth. You don't need Wi-Fi, a cable or Bluetooth pairing.

Contents:
1. [What you need](#1-what-you-need)
2. [Install](#2-install)
3. [Connect for the first time](#3-connect-for-the-first-time)
4. [Present with PowerPoint or Impress](#4-present-with-powerpoint-or-libreoffice-impress)
5. [Present anything else](#5-present-anything-else-google-slides-canva-pdfs)
6. [A laptop without PuppeTier](#6-a-laptop-without-puppetier-bluetooth-keyboard)
7. [The laptop app](#7-the-laptop-app)
8. [Updates](#8-updates)
9. [Problems and fixes](#9-problems-and-fixes)
10. [Remove PuppeTier](#10-remove-puppetier)

---

## 1. What you need

| | Phone | Laptop |
|---|---|---|
| System | Android 8 or newer | Windows 10 or 11 |
| Bluetooth | Yes | Yes. Almost every laptop has it. |
| Presentation app | | PowerPoint or LibreOffice Impress for the full experience. Anything else works with NEXT and BACK. |

Both apps are free, with no account and no ads.

## 2. Install

Everything comes from the release page: **https://github.com/Sayandeep1013/PuppeTier/releases/latest**

### On the laptop

1. Download **`PuppeTier.exe`**.
2. Move it somewhere permanent, like your **Desktop** or **Documents**. Don't put it in *Program Files*, because PuppeTier updates itself in place.
3. Double-click it.
4. If Windows says **"Windows protected your PC"**, click **More info**, then **Run anyway**. It only asks the first time. PuppeTier is signed with its own certificate, which Windows doesn't recognise yet.
5. The window shows the laptop's name, for example **Orange Guava**. Under it you should see a green dot and **Ready · phones nearby can see this laptop**.

### On the phone

1. Open the release page on the phone and tap **`PuppeTier-Android.apk`** to download it. Someone can also send you the file over WhatsApp, Telegram or Drive.
2. Open the downloaded file. Android asks to allow **Install unknown apps** for the app you opened it from (Chrome, Files, WhatsApp…). Allow it, go back and tap **Install**.
3. Open **PuppeTier**. Your phone gets a name too, for example **Green Radish**.
4. Tap **Allow** when it asks about **Nearby devices**, and turn Bluetooth on if it asks.

> Ignore `PuppeTier-Play.aab` on the release page. That file is for the Google Play Store and phones can't install it.

## 3. Connect for the first time

1. Keep the phone near the laptop, with PuppeTier open on both.
2. On the phone, the laptop's name appears under **Laptops nearby** within a few seconds. Tap it.
3. On the laptop, a card asks: **"Green Radish wants to control your slides"**. Click **Allow**.
4. The phone switches to the remote. The laptop says **Connected to Green Radish**.

You only do this once. Next time, open PuppeTier on the phone and it reconnects by itself.

> **Block** stops that phone from connecting. To undo it, open **Phones** on the laptop and choose **Unblock**.

## 4. Present with PowerPoint or LibreOffice Impress

Open your presentation on the laptop. You don't need to start the slideshow: the phone can do that.

### The remote screen

| Part | What it does |
|---|---|
| **NEXT** (big button) | Next slide or next animation. It reacts the moment you touch it, and the phone buzzes. |
| **BACK** | One step back. |
| **Volume down / volume up** | The same as NEXT / BACK, so the phone can stay in your pocket. You can switch this off in the **⋮** menu. |
| **Laptop name** with a dot at the top | Green means connected. The line under it says what's happening, for example *Live on the big screen*. |
| **Timer** | Talk time. It starts when the slideshow starts. |
| **Eye button** | Blanks the big screen to black, for when you want everyone looking at you. Tap again to bring the slides back. |
| **Slide card** | The current slide's picture, its number (*2 / 6*), its title and how far you are through the deck. Before the show it has **Start slideshow** and, if you're past slide 1, **From slide N**. |
| **Next press shows** | What NEXT will do: the next slide, or *2 of 4 animations on this slide* (PowerPoint). |
| **Notes** | Your speaker notes. Tap the card to hide them. |
| **Slide strip** | Small pictures of every slide. Tap one to **preview it on your phone only**. Tap it again, or tap **Show everyone**, to jump there on the big screen. |

### The ⋮ menu

| Item | What it does |
|---|---|
| Restart the timer | Sets the timer back to 0:00. |
| Back to the first slide | Jumps to slide 1. During a show it asks first. |
| End the slideshow | Ends it on the laptop. It asks first. |
| Volume buttons = Next/Back | Turns the volume-key shortcut on or off. |
| Switch laptop | Goes back to the list of laptops. |
| Use as a Bluetooth keyboard | See [section 6](#6-a-laptop-without-puppetier-bluetooth-keyboard). |
| About and updates | Version, updates, help. |

Anything the audience would notice, like ending the show, jumping to slide 1 or leaving the laptop, asks **"Are you sure?"** first.

**After the last slide:** the phone says *Nothing: the slideshow has ended*. One more NEXT closes the show.

## 5. Present anything else (Google Slides, Canva, PDFs)

When PowerPoint and Impress aren't open, NEXT and BACK are sent as **arrow keys** to whatever app is in front on the laptop. The phone shows which app that is: *Buttons press keys in Chrome*.

- Start the slideshow on the laptop the normal way (in Google Slides, click **Slideshow**).
- **Start (F5)** and **End (Esc)** buttons on the phone press those keys for you.
- If a deck is open in Impress or PowerPoint *and* you're in another app, a switch at the top lets you choose what the buttons drive: **Impress | Keys**.

The phone only ever sees the app's name, never your window titles or other screen contents.

## 6. A laptop without PuppeTier (Bluetooth keyboard)

Presenting from someone else's laptop where you can't install anything? The phone can act as a **Bluetooth keyboard** instead. This works on Windows, Mac, Linux and Chromebooks.

1. On the phone's home screen, tap **Laptop without PuppeTier?**
2. The first time, pair once: tap **Connect a new laptop** and follow the steps. Check that the code on both screens matches.
3. Tap the laptop to connect.

You get NEXT and BACK (arrow keys), **Start** (F5), **From this slide** (Shift+F5), **Blank** (B), **Go to slide** (type a number) and **End** (Esc). You don't get slide pictures or notes, because the laptop app is what provides those.

## 7. The laptop app

| Part | What it does |
|---|---|
| **THIS LAPTOP IS** Orange Guava | The name phones see. The colour and shape match on the phone. |
| **Status** | Bluetooth state, and which phone is connected. |
| **Slides** | What PuppeTier is driving, for example *Impress · Talk.pptx · slide 3 of 12*. |
| **Phones** | Every phone that ever asked. **Forget** makes it ask again next time. **Unblock** undoes a Block. |
| **Settings** | **Start with Windows** starts PuppeTier quietly at sign-in. **Keep running when I close this window** keeps it in the tray. |
| **Updates** | Your version, **Check for updates** and **Install update**. |

**Closing the window** doesn't stop PuppeTier. It waits in the **tray**, the small icons near the clock. Right-click the tray icon for **Open PuppeTier**, **Check for updates** and **Quit PuppeTier**.

## 8. Updates

Both apps update **from inside the app**, so you never go back to the website.

- **Laptop:** when there's a new version, a card says **Update available**. Click **Install update**. PuppeTier downloads it and checks it's genuinely signed by PuppeTier. It then restarts itself in a few seconds, and your phone reconnects by itself.
- **Phone:** a card says **Update vX is ready**. Tap **Update**.
  - The first time, Android asks you to allow PuppeTier to install apps. Tap **Open settings**, switch it on and come back.
  - Then tap **Update** in Android's own box.
  - If **Google Play Protect** says *App scan recommended*, tap **Scan app**. When Google says *This app looks safe*, tap **Install**. PuppeTier isn't on the Play Store yet, so Play Protect doesn't know it.
  - Updates wait while you're connected to a laptop, because installing restarts the app. Use them from the home screen or **⋮ → About and updates**.

Both apps check by themselves about every 6 hours. Nothing installs without you pressing the button.

## 9. Problems and fixes

| What you see | Try this |
|---|---|
| The laptop doesn't appear on the phone | 1. Check that PuppeTier is open on the laptop and that it says *Ready*. 2. Turn Bluetooth off and on on both. 3. Move closer. |
| Laptop says *Not visible to phones yet* | The laptop's Bluetooth is off or doesn't support this. Turn Bluetooth on in Windows Settings. If it stays, use [Bluetooth keyboard mode](#6-a-laptop-without-puppetier-bluetooth-keyboard). |
| Phone says *Click Allow on Orange Guava* | Look for the Allow card in the PuppeTier window on the laptop. If the window is closed, open it from the tray. |
| Phone says *Blocked* | On the laptop: **Phones** → that phone → **Unblock**. |
| NEXT does nothing in Google Slides or a PDF | Click once on the slideshow on the laptop so it's the app in front, then try again. |
| PowerPoint or Impress isn't detected | Open the presentation file (not just the app), then wait a couple of seconds. |
| *Reconnecting…* | You walked out of range, or the laptop went to sleep. Come closer or wake the laptop. It reconnects by itself. |
| "Windows protected your PC" | **More info** → **Run anyway**. It's only the first time. |
| The phone can't install the APK | Allow **Install unknown apps** for the app you opened the file from. |
| Google Play Protect warns about PuppeTier | Tap **Scan app** (recommended), then **Install** when it says the app looks safe. It appears because PuppeTier isn't on the Play Store yet. |

Still stuck? See [how to report a problem](TESTING.md#how-to-report).

## 10. Remove PuppeTier

- **Laptop:** right-click the tray icon → **Quit PuppeTier**, then delete `PuppeTier.exe`. To remove its settings too, press **Win + R**, type `%APPDATA%\PuppeTier`, press Enter and delete that folder. Do the same for `%LOCALAPPDATA%\PuppeTier`.
- **Phone:** uninstall it like any app. To keep the app but get a new name, go to **App info → Storage → Clear data**.

See also: [Privacy](PRIVACY.md).
