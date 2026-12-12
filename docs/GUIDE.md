# PuppeTier user guide

PuppeTier turns your Android phone into a remote for presentations on your Windows laptop. It has two parts:
- **PuppeTier for Windows** runs on the laptop that shows the slides on the TV or projector.
- **PuppeTier for Android** is the remote in your hand.

They talk over **Bluetooth**, or over **Wi-Fi, a hotspot or a USB cable**. You don't need internet or an account. The [questions and answers](#11-can-i-questions-and-answers) cover most *"but what if…"* cases.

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
11. [Can I…? Questions and answers](#11-can-i-questions-and-answers)

---

## 1. What you need

| | Phone | Laptop |
|---|---|---|
| System | Android 8 or newer | 64-bit Windows 10 (version 2004 or newer) or Windows 11. Desktop PCs work too. |
| Connection | One of: Bluetooth, the same Wi-Fi, a hotspot, or a USB cable | The same one |
| Presentation app | | PowerPoint or LibreOffice Impress for the full experience. Anything else works with NEXT and BACK. |

Both apps are free, with no account and no ads.

## 2. Install

Everything comes from the release page: **https://github.com/Sayandeep1013/PuppeTier/releases/latest**

### On the laptop

1. Download **`PuppeTier.exe`**.
2. Move it somewhere permanent, like your **Desktop** or **Documents**. Don't put it in *Program Files*, because PuppeTier updates itself in place.
3. Double-click it.
4. If Windows says **"Windows protected your PC"**, click **More info**, then **Run anyway**. It only asks the first time. PuppeTier is signed with its own certificate, which Windows doesn't recognise yet. No *Run anyway*? See [Windows won't run it](#windows-wont-run-puppetierexe).
5. The window shows the laptop's name, for example **Orange Guava**. Under it you should see a green dot and **Ready**.

### On the phone

1. Open the release page on the phone and tap **`PuppeTier-Android.apk`** to download it. Someone can also send you the file over WhatsApp, Telegram or Drive.
2. Open the downloaded file. Android asks to allow **Install unknown apps** for the app you opened it from (Chrome, Files, WhatsApp…). Allow it, go back and tap **Install**.
   - **Samsung phones** block this at first. Open **Settings → Security and privacy → Auto Blocker**, switch it off, install PuppeTier, then switch it back on.
3. Open **PuppeTier**. Your phone gets a name too, for example **Green Radish**.
4. Tap **Allow** when it asks about **Nearby devices**, and turn Bluetooth on if it asks. Android 8 to 11 asks for **Location** instead, and Location has to be switched on: that's how those versions let any app search for Bluetooth devices. PuppeTier doesn't use or store where you are.

> Ignore `PuppeTier-Play.aab` on the release page. That file is for the Google Play Store and phones can't install it.

## 3. Connect for the first time

### Over Bluetooth (the easiest)

1. Keep the phone near the laptop, with PuppeTier open on both.
2. On the phone, the laptop's name appears under **Laptops nearby** within a few seconds. Tap it.
3. On the laptop, a card asks: **"Green Radish wants to control your slides"**. Click **Allow**.
4. The phone switches to the remote. The laptop says **Connected to Green Radish**.

You only do this once. Next time, open PuppeTier on the phone and it reconnects by itself.

### Over Wi-Fi, a hotspot or a USB cable

Use this when the laptop has no Bluetooth, or Bluetooth won't connect. Both apps need version 1.1.0 or newer. **If the laptop app has no *Wi-Fi, hotspot or USB cable* under *Ways to connect*, it's an older version: [update it](#8-updates).**

Both apps show these steps. On the laptop, click **Wi-Fi, hotspot or USB cable** near the top of the window: its buttons open the right Windows settings. On the phone, tap **Wi-Fi, hotspot or USB cable**, then pick one:

| Way | What to do | Good to know |
|---|---|---|
| **The same Wi-Fi** | Put both on the same Wi-Fi. | Best at home. Guest, hotel and university Wi-Fi often keeps devices apart. |
| **The phone's hotspot** | Turn on the hotspot on the phone and join it on the laptop like any Wi-Fi. | Works almost anywhere. The laptop may use your mobile data for its own internet. If the laptop can't see the hotspot, set it to **2.4 GHz**. |
| **A USB cable** | Plug the phone into the laptop and turn on **USB tethering** on the phone. | The laptop may use your mobile data, so turn it off after your talk. Pixel 6 and newer may not work this way on Windows 10. |
| **The laptop's hotspot** | Windows Settings → Network & internet → **Mobile hotspot**. Join it on the phone. | Windows only offers it while the laptop itself is online. |

Then tap the laptop's name on the phone. Check that **both screens show the same 4 digits** and click **Allow** on the laptop. Wi-Fi asks once, even if you already allowed the phone over Bluetooth.

**The laptop doesn't show up?** On the laptop, open **Phone not showing up? Connect by address**. Type the address shown at the bottom of the phone's Wi-Fi screen, then tap **Connect** on the phone. If that doesn't work either, the Wi-Fi keeps devices apart: use the phone's hotspot or a cable.

If you allow a phone over both Bluetooth and Wi-Fi, it switches by itself when one of them drops.

> **Block** stops that phone from connecting. To undo it, open **Phones** on the laptop and choose **Unblock**.

## 4. Present with PowerPoint or LibreOffice Impress

Open your presentation on the laptop. You don't need to start the slideshow: the phone can do that.

### The remote screen

| Part | What it does |
|---|---|
| **NEXT** (big button) | Next slide or next animation. It reacts the moment you touch it, and the phone buzzes. |
| **BACK** | One step back. |
| **Volume down / volume up** | The same as NEXT / BACK, so you can press without looking. Keep PuppeTier open with the screen on. You can switch this off in the **⋮** menu. |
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

**Before a talk:** keep PuppeTier on screen, because a locked phone can't press NEXT. PuppeTier keeps the screen on by itself while you're connected. Switch on **Do Not Disturb**, so a call doesn't cover the buttons.

**Files from email or the web:** PowerPoint opens them in *Protected View*. Click **Enable Editing** on the laptop first.

**After the last slide:** the phone says *Nothing: the slideshow has ended*. One more NEXT closes the show.

## 5. Present anything else (Google Slides, Canva, PDFs)

When PowerPoint and Impress aren't open, NEXT and BACK are sent as **arrow keys** to whatever app is in front on the laptop. The phone shows which app that is: *Buttons press keys in Chrome*.

- Start the slideshow on the laptop the normal way (in Google Slides, click **Slideshow**).
- In a PDF viewer or another app, **Start (F5)** and **End (Esc)** on the phone press those keys for you. In a browser there's no Start button, because F5 would reload the page.
- If a deck is open in Impress or PowerPoint *and* you're in another app, a switch at the top lets you choose what the buttons drive: **Impress | Keys**.

The phone only ever sees the app's name, never your window titles or other screen contents.

## 6. A laptop without PuppeTier (Bluetooth keyboard)

Presenting from someone else's laptop where you can't install anything? This works on Windows, Mac, Linux and Chromebooks.

**You need:** Bluetooth on that computer, and Android 9 or newer on the phone. A few phones can't be a keyboard because their maker left it out. PuppeTier tells you if yours is one of them.

1. On the phone's home screen, tap **Laptop without PuppeTier?**
2. The first time, pair once: tap **Connect a new laptop** and follow the steps. Check that the code on both screens matches.
3. Tap the laptop to connect, and keep PuppeTier on screen: the keyboard disconnects when you leave the app.
4. Start the slideshow **on the computer**. The phone's **Start** button presses F5, which starts PowerPoint on Windows but not Keynote, Google Slides or PowerPoint on a Mac.

You get NEXT and BACK (arrow keys), **Start** (F5), **From this slide** (Shift+F5), **Blank** (B), **Go to slide** (type a number) and **End** (Esc). You don't get slide pictures or notes, because the laptop app is what provides those.

## 7. The laptop app

| Part | What it does |
|---|---|
| **THIS LAPTOP IS** Orange Guava | The name phones see. The colour and shape match on the phone. |
| **Ways to connect** | If **Bluetooth** and **Wi-Fi, hotspot or USB cable** are ready. Click the second one for the steps, with buttons that open the right Windows settings. You can also switch it off there. **Connect by address** is here too. |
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
| The laptop doesn't appear on the phone | 1. Check that PuppeTier is open on the laptop and that it says *Ready*. 2. Turn Bluetooth off and on on both. 3. Move closer. 4. Use [Wi-Fi, a hotspot or a USB cable](#over-wi-fi-a-hotspot-or-a-usb-cable). 5. On Android 8 to 11, switch Location on. |
| Laptop says *Not visible to phones yet* | Bluetooth is off or can't do this, and the laptop isn't on a network. Turn Bluetooth on, or join the phone's hotspot. |
| It doesn't connect over Wi-Fi | Turn off any **VPN** on the phone and laptop. On guest or office Wi-Fi, use the phone's hotspot. On a company laptop, try **Connect by address** or Bluetooth. |
| The two screens show **different** digits | Click **Block**: that's not your phone, or something sits in between. |
| Phone says *Click Allow on Orange Guava* | Look for the Allow card in the PuppeTier window on the laptop. If the window is closed, open it from the tray. |
| Phone says *Blocked* | On the laptop: **Phones** → that phone → **Unblock**. |
| NEXT does nothing in Google Slides or a PDF | Click once on the slideshow on the laptop so it's the app in front, then try again. |
| PowerPoint or Impress isn't detected | Open the presentation file (not just the app), then wait a couple of seconds. |
| *Reconnecting…* | You walked out of range, or the laptop went to sleep. Come closer or wake the laptop. It reconnects by itself. Connected by address? Click **Connect** on the laptop again. |
| *… isn't answering* | PowerPoint or LibreOffice is showing a pop-up on the laptop. Close it. |
| LibreOffice is open, but there are no pictures or notes | Portable and Microsoft Store versions of LibreOffice only take Next and Back. Install the normal one from libreoffice.org. |
| "Windows protected your PC" | **More info** → **Run anyway**. It's only the first time. |
| The phone can't install the APK | Allow **Install unknown apps** for the app you opened the file from. |
| Google Play Protect warns about PuppeTier | Tap **Scan app** (recommended), then **Install** when it says the app looks safe. It appears because PuppeTier isn't on the Play Store yet. |

### Windows won't run PuppeTier.exe

Some laptops only run apps Windows already knows, and then there's no *Run anyway*:
- **Smart App Control** (new Windows 11 PCs): Windows can't make an exception for one app. We don't recommend switching it off just for PuppeTier.
- **Windows in S mode:** only runs apps from the Microsoft Store.
- **Company or school laptops:** the IT department may block new apps.

On these, use [Bluetooth keyboard mode](#6-a-laptop-without-puppetier-bluetooth-keyboard): it needs nothing on the laptop.

Still stuck? See [how to report a problem](TESTING.md#how-to-report).

## 10. Remove PuppeTier

- **Laptop:** switch off **Start with Windows**, right-click the tray icon → **Quit PuppeTier**, then delete `PuppeTier.exe`. To remove its settings too, press **Win + R**, type `%APPDATA%\PuppeTier`, press Enter and delete that folder. Do the same for `%LOCALAPPDATA%\PuppeTier` and `%TEMP%\PuppeTier` (small slide pictures).
- **Phone:** uninstall it like any app. To keep the app but get a new name, go to **App info → Storage → Clear data**.
- **On a borrowed or classroom PC,** do all of the above. If you used keyboard mode, also remove your phone under *Bluetooth devices* on that PC.

## 11. Can I…? Questions and answers

### Connecting

| Question | Answer |
|---|---|
| **Can I use it if the PC doesn't have the PuppeTier app?** | Yes, if that PC has Bluetooth. Use [Bluetooth keyboard mode](#6-a-laptop-without-puppetier-bluetooth-keyboard). You get NEXT, BACK, blank and go to slide, but no pictures or notes. |
| **And if that PC has no Bluetooth either?** | Then no. Run PuppeTier on it and use Wi-Fi, a hotspot or a cable, or plug in a small USB Bluetooth adapter. |
| **Can I use it on a PC without Bluetooth that does have PuppeTier?** | Yes, over the same Wi-Fi, a hotspot or a USB cable. |
| **Do I need internet or Wi-Fi?** | No. Bluetooth needs neither. The phone's hotspot and a USB cable also work without internet. |
| **Does it work on hotel, guest or university Wi-Fi?** | Often not, because those keep devices apart. Use Bluetooth, the phone's hotspot or a cable there. |
| **Is plugging in a USB cable enough?** | No. Also turn on **USB tethering** on the phone. |
| **Can I use an iPhone?** | There's no iPhone app. |
| **Can I control a Mac, Linux PC or Chromebook?** | Yes, in keyboard mode. The laptop app is only for Windows. |
| **Can two phones control one laptop?** | Yes. Each one is allowed separately. |
| **Can someone in the audience take over?** | Not without you clicking **Allow** on the laptop. If someone asks while you're presenting, PuppeTier waits until you're done instead of popping up over your slides. |
| **Why does it ask Allow again over Wi-Fi?** | On a shared network, the 4 digits prove it's really your phone. It asks once. |
| **Will Windows ask about the firewall?** | It shouldn't. The laptop calls the phone, so nothing has to be opened. |

### Controlling

| Question | Answer |
|---|---|
| **Can I start the slideshow from the phone?** | Yes in PowerPoint and Impress. In a browser (Google Slides, Canva), start it on the laptop. |
| **Can I lock the phone or put it in my pocket?** | Locking it stops the buttons, though your slides stay put. Keep PuppeTier on screen. |
| **What if someone calls me?** | The slides don't move. Go back to PuppeTier after the call and it reconnects. *Do Not Disturb* avoids it. |
| **What if the connection drops mid-talk?** | The show keeps running on the laptop. The phone reconnects by itself. Presses made meanwhile are dropped, so nothing jumps later. |
| **Will the laptop fall asleep?** | Not while a phone is connected, unless you close the lid. |
| **Does it skip hidden slides?** | Yes, like PowerPoint does. They're marked *Hidden* on the phone. |
| **I set PowerPoint to show only some slides. Does Start respect that?** | Yes. *From slide N* and jumping show the whole deck. |
| **I changed a slide. Will the phone show it?** | Yes, at the latest when you start the show. |
| **Does it work with Presenter View or two screens?** | It should with PowerPoint and Impress: PuppeTier controls the show itself, not the window. With Google Slides, keep the slideshow window in front. |
| **Can it point with a laser or move the mouse?** | No. |

See also: [Privacy](PRIVACY.md).
