# Testing PuppeTier with friends

About 15 minutes per person. You need:
- A **Windows 10/11 laptop** with Bluetooth.
- An **Android phone** (Android 8 or newer).
- A presentation open in **PowerPoint** or **LibreOffice Impress** (free: libreoffice.org).

## 1. Get the two apps

Both come from the latest release: https://github.com/Sayandeep1013/PuppeTier/releases/latest
- **Laptop:** download `PuppeTier.exe`.
- **Phone:** open the page on the phone and download `PuppeTier-Android.apk`. Or send it over WhatsApp or Drive.

## 2. Install

**Laptop**
1. Put `PuppeTier.exe` somewhere you can write to, e.g. the Desktop or Documents, not *Program Files*. Double-click it.
2. The first time, Windows may say **"Windows protected your PC"**. Click **More info → Run anyway**. The app is signed with our own certificate, which Windows doesn't know yet.
3. A window opens with a name like **Orange Guava**.
   - ✅ Expect: the line under the name says *"Ready · phones nearby can see this laptop"* with a green dot.

**Phone**
1. Open `PuppeTier-Android.apk` on the phone. When Android asks, allow *"Install unknown apps"* for the app you opened it from (Files, Chrome, Drive or WhatsApp).
2. Open **PuppeTier**. It shows its own name, e.g. **Jade Peach**.
3. Tap **Allow** when it asks for *Nearby devices*. Turn Bluetooth on if it asks.

## 3. Connect

1. On the phone, under **Laptops nearby**, tap the laptop's name.
   - ✅ Expect: within about 5 seconds it appears.
2. On the laptop, a card pops up: *"Jade Peach wants to control your slides"*. Click **Allow**.
   - ✅ Expect: the phone switches to the remote, and the laptop pill says *"Connected to Jade Peach"*.
3. Close the PuppeTier window on the laptop with the X. Then quit and reopen the phone app.
   - ✅ Expect: PuppeTier stays in the tray (near the clock). The phone reconnects by itself, with no Allow this time.

## 4. Present with PowerPoint or Impress

1. Open your presentation on the laptop. Don't start the slideshow.
   - ✅ Expect on the phone:
     - the app name and the file name
     - a picture of the current slide
     - "Slide 1 / N"
     - your speaker notes
     - a strip of slide pictures at the bottom
2. Tap **Start slideshow** on the phone.
   - ✅ Expect: the slideshow starts on the laptop. The phone says *"Live on the big screen"* and the timer starts.
3. Press **NEXT** a few times, then **BACK**.
   - ✅ Expect: the laptop follows instantly. On the phone, the number, picture, title, notes and "Next press shows" all update.
4. Press the **volume down** and **volume up** keys.
   - ✅ Expect: the same as NEXT and BACK.
5. In the strip, tap a slide. Then tap it again, or tap **Show everyone**.
   - ✅ Expect: the first tap only previews it on the phone. The second tap shows it on the laptop.
6. Tap the **eye** button at the top.
   - ✅ Expect: the laptop screen goes black and the phone says *"Screen is blank"*. Tap again to bring it back.
7. Go to the last slide and press **NEXT** once more.
   - ✅ Expect: *"Nothing: the slideshow has ended"*. Press NEXT again and the slideshow closes.
8. In the **⋮** menu, try **End the slideshow** and **Back to the first slide**.
9. PowerPoint only: on a slide with animations, NEXT plays them one by one, and the phone shows *"2 of 4 animations on this slide"*.

## 5. Present from a browser (Google Slides, Canva, PDF)

1. Close PowerPoint/Impress. Open Google Slides in the browser and start its slideshow on the laptop.
   - ✅ Expect: the phone shows *"Buttons press keys in Chrome"* (or Edge, Opera…).
2. Press **NEXT** and **BACK**.
   - ✅ Expect: the slides move.
3. Optional: open a deck in Impress again *and* stay in the browser.
   - ✅ Expect: the phone shows **Impress | Keys** at the top so you can choose.

## 6. Things that should recover by themselves

- **Walk away** about 15 m with the phone, then come back.
  - ✅ Expect: *"Reconnecting…"*, then connected again.
- **Quit PuppeTier on the laptop** (tray icon → Quit), then start it again.
  - ✅ Expect: the phone reconnects within a few seconds.
- **Turn the phone's Bluetooth off and on.**
  - ✅ Expect: the phone asks you to turn it on, then finds the laptop again.

## 7. Updates (when a newer version is out)

- **Laptop:** PuppeTier shows *"Update available"* (or click **Check for updates**). Click **Update**.
  - ✅ Expect: a progress bar, then PuppeTier closes and opens again by itself with *"Updated to vX"*. Windows shows no warning this time.
- **Phone:** a card says *"Update to vX available"*. Tap **Update**, then **Install** in Android's dialog.
  - ✅ Expect: the app restarts on the new version and reconnects to the laptop.

## 8. If something goes wrong, send us

1. What you did, what you expected, and what happened. A phone screenshot helps.
2. The laptop's log file. Press **Win + R**, paste `%LOCALAPPDATA%\PuppeTier`, press Enter, and send `pptier.log`.
3. The phone model and the laptop model.

## Starting fresh

- **Laptop:** in PuppeTier, click **Forget** next to a phone to make it ask for Allow again.
- **Phone:** long-press PuppeTier → App info → Storage → Clear data. This gives the phone a new name.
- **Remove completely:**
  - Laptop: quit PuppeTier, delete `PuppeTier.exe`, and delete the folders `%APPDATA%\PuppeTier` and `%LOCALAPPDATA%\PuppeTier`.
  - Phone: uninstall the app.
