# Test PuppeTier

Thanks for helping! Start at the top and follow along. You don't need to know anything about PuppeTier first. The main part takes about **30 minutes**.

**Short on time?** Do steps 1 to 5, then [send the results](#step-9-send-the-results). That's about 15 minutes and already helps a lot.

**Steps:** 1 [Download](#step-1-download) · 2 [Install](#step-2-install-5-min) · 3 [Connect](#step-3-connect-3-min) · 4 [Learn the buttons](#step-4-learn-the-buttons-2-min) · 5 [Present](#step-5-present-7-min) · 6 [Other ways to connect](#step-6-other-ways-to-connect-8-min) · 7 [Other apps](#step-7-other-apps-3-min) · 8 [Break it](#step-8-break-it-5-min) · 9 [Send the results](#step-9-send-the-results)

## What PuppeTier is

PuppeTier turns an **Android phone into a remote for presentations** on a Windows laptop. You walk around the room and press **NEXT** on the phone. The phone also shows the current slide, what comes next, your speaker notes and a timer. The audience only sees the slides.

It's two small apps that talk to each other:
- **The laptop app** runs on the laptop with the slides, and moves them.
- **The phone app** is the remote in your hand.

They connect over **Bluetooth**, the **same Wi-Fi**, a **hotspot** or a **USB cable**. There's no account, and presenting needs no internet.

## What you need

- A **Windows 10 or 11 laptop** or desktop PC. Bluetooth helps, but isn't required.
- An **Android phone**, version 8 or newer. iPhones don't work.
- **PowerPoint**, or the free **LibreOffice** from [libreoffice.org](https://www.libreoffice.org/download/download-libreoffice/).

Write down your **phone model and Android version** (*Settings → About phone*), and your **laptop model and Windows version** (press **Win + R**, type `winver`).

<details>
<summary><b>Which devices help us most?</b></summary>

So far PuppeTier has been tried by hand on one phone (Nothing, Android 17) and one laptop (Windows 11, LibreOffice), plus simulated phones and online test PCs. **Real PowerPoint, hotspots and the Bluetooth keyboard way haven't been tried by hand yet.** Got one of these? Please tell us first how it went there:

| Device | Why |
|---|---|
| **Laptop with real Microsoft PowerPoint** | Our biggest gap. |
| **Samsung** phone | *Auto Blocker* stops the install until you switch it off. |
| **Xiaomi / Redmi / POCO, Oppo / Realme / OnePlus, Vivo** | Strict battery saving may cut the connection. Some can't act as a Bluetooth keyboard. |
| **Motorola, Huawei, Sony, Fairphone** | Some can't act as a Bluetooth keyboard. |
| **Pixel 6 or newer** | Its USB cable connection is a newer kind. |
| **An old or small phone** (Android 8 to 11), or one with **large text** | Needs Location for Bluetooth. Text may not fit. |
| **Small 1366×768 laptop, or Windows set to 150% size** | Does the whole window fit? |
| **Windows 10**, an **ARM (Snapdragon) laptop**, or a **PC without Bluetooth** | Different Bluetooth, or none. |
| **Company or school laptop**, or a **VPN** on either device | Company rules, firewalls and VPNs can block things. |

</details>

---

## Step 1. Download

| On your… | Download | What it is |
|---|---|---|
| **Laptop** | **[PuppeTier.exe](https://github.com/Sayandeep1013/PuppeTier/releases/latest/download/PuppeTier.exe)** | The laptop app (about 75 MB) |
| **Laptop** | **[PuppeTier-test-deck.pptx](https://github.com/Sayandeep1013/PuppeTier/raw/main/docs/PuppeTier-test-deck.pptx)** | A ready-made presentation for this test. Each slide says what to try. |
| **Phone** | **[PuppeTier-Android.apk](https://github.com/Sayandeep1013/PuppeTier/releases/latest/download/PuppeTier-Android.apk)** | The phone app (about 10 MB). Open this page on the phone and tap the link. |

- These links always give the newest version. You need **1.1.0 or newer on both**: older ones only know Bluetooth.
- **Already have PuppeTier?** Update it from inside: **Install update** on the laptop. On the phone, **⋮ → About → Check for updates**.
- The browser says the file *isn't commonly downloaded* or *might be harmful*? That's because PuppeTier is new. On the laptop, choose **… → Keep**. On the phone, tap **Download anyway**.
- On the [full release page](https://github.com/Sayandeep1013/PuppeTier/releases/latest), ignore `PuppeTier-Play.aab`. Phones can't install it.

## Step 2. Install (5 min)

For every check from here on, note **✅** if it matches and **❌** if it doesn't.

| # | Do this | ✅ Expect |
|---|---|---|
| A1 | **Laptop:** move `PuppeTier.exe` to the Desktop and double-click it. If you see *Windows protected your PC*, click **More info → Run anyway**. No *Run anyway*? Stop and tell us: see [Windows won't run it](GUIDE.md#windows-wont-run-puppetierexe). | A window opens with a two-word name, e.g. *Orange Guava*, and a green dot with **Ready**. The whole window fits on the screen. |
| A2 | **Phone:** open the downloaded `PuppeTier-Android.apk`. Allow *Install unknown apps* if asked, go back and tap **Install**. If **Play Protect** asks, tap **Scan app**, then **Install**. <br>**Samsung:** first switch off **Settings → Security and privacy → Auto Blocker**. Switch it back on afterwards. | The app installs. |
| A3 | Open PuppeTier on the phone and allow *Nearby devices*. Android 8 to 11 asks for *Location* instead, and Location must be switched on. Turn Bluetooth on if asked. | The phone shows its own name, e.g. *Green Radish*. |
| A4 | Compare the first screen of both apps with these pictures. | **Phone:** *Wi-Fi, hotspot or USB cable* and *Laptop without PuppeTier?* are there. **Laptop:** *Bluetooth* and *Wi-Fi, hotspot or USB cable* are under *Ways to connect*, without scrolling. |
| A5 | **Laptop:** click **Wi-Fi, hotspot or USB cable**. Try the buttons *Wi-Fi settings*, *Join it* and *Turn it on*. | The steps for each way open. Every button opens the right Windows settings page. |

<p align="center">
<img src="images/android-home.png" width="230" alt="Phone: the laptop's name under Laptops nearby, and other ways to connect below">
&nbsp;&nbsp;&nbsp;
<img src="images/windows.png" width="270" alt="Laptop: the laptop's name, Ready, and the ways to connect with their steps">
</p>

## Step 3. Connect (3 min)

We start with **Bluetooth**, because it's the easiest. **No Bluetooth on the laptop?** Do check **W1** in [step 6](#step-6-other-ways-to-connect-8-min) now, then go on to step 4.

| # | Do this | ✅ Expect |
|---|---|---|
| B1 | Have PuppeTier open on both, and Bluetooth on. Look at **Laptops nearby** on the phone. | Your laptop's name appears within about 5 seconds. |
| B2 | Tap it. | The phone says *Click Allow on …*. The laptop asks *"… wants to control your slides"*. |
| B3 | Click **Allow** on the laptop. | The phone switches to the remote. The laptop says **Connected to …**. |
| B4 | Close the laptop window with **X**. | The phone stays connected. PuppeTier keeps running next to the clock (look behind the **^** arrow). Click its icon to get the window back. |
| B5 | Close PuppeTier on the phone (swipe it away), then open it again. | It reconnects by itself, without asking again. |

**It doesn't connect?** See [Problems and fixes](GUIDE.md#9-problems-and-fixes), and tell us what you saw.

## Step 4. Learn the buttons (2 min)

| On the phone | What it does |
|---|---|
| **NEXT** | Next slide or animation |
| **BACK** | One step back |
| **Volume down / up** | The same as NEXT / BACK, without looking |
| **Start slideshow** | Starts the show on the laptop |
| **Eye button** | Turns the big screen black. Tap again to bring it back. |
| **Timer** | How long you've been talking |
| **Next press shows** | What NEXT will do |
| **Notes** | Your speaker notes. Scroll down if you don't see them. Tap to hide them. |
| **Strip of small slides** | Tap one to look at it on the phone only. **Show everyone** puts it on the big screen. |
| **⋮** | Restart the timer, back to the first slide, end the show, switch laptop, updates |

<p align="center">
<img src="images/android-remote-live.png" width="250" alt="The remote during a show: slide picture, what comes next, slide strip, NEXT and BACK">
</p>

## Step 5. Present (7 min)

Open **PuppeTier-test-deck.pptx** on the laptop. **Don't** start the slideshow: the phone does that.

| # | Do this | ✅ Expect |
|---|---|---|
| C1 | *(PowerPoint)* You see a yellow bar, *Protected View*. Look at the phone before you click anything, then click **Enable Editing** on the laptop. | The phone says to click **Enable Editing**. After you do, C2 works. |
| C2 | Look at the phone. | The file name, a picture of slide 1, *1 / 8*, your notes and the strip of slides. |
| C3 | Tap **Start slideshow**. | The show starts on the laptop. The phone says *Live on the big screen* and the timer runs. |
| C4 | **NEXT**, **BACK**, **NEXT**, **NEXT**. You're now on slide 3. | The laptop follows at once, every time. The picture, number and notes on the phone follow too. |
| C5 | Press **volume down**, **volume up**, then **volume down** again. | The same as NEXT, BACK, NEXT. You're on slide 4. |
| C6 | Slide 4: press **NEXT** three times. | One line appears at a time. In PowerPoint the phone counts them, e.g. *2 of 3 animations on this slide*. |
| C7 | Press **NEXT** once more. | It goes from slide 4 to **6**. Slide 5 is hidden and is skipped. In the strip it's marked *Hidden*. |
| C8 | Slide 6: in the strip, tap slide 2 **once**. | You see it on the phone only. The big screen doesn't change. |
| C9 | Tap **Show everyone**. | The big screen jumps to slide 2. |
| C10 | Jump to slide 7 the same way. Tap the **eye** button, then tap it again. | The big screen goes black, then comes back. |
| C11 | Scroll to the notes on slide 7 and tap them. Tap again. | The whole long note is readable. It hides, then comes back. |
| C12 | Go to slide 8 and press **NEXT** twice. | Two lines appear, one at a time. The show doesn't end yet. |
| C13 | Press **NEXT**, then **NEXT** again. | First the phone says *The slideshow has ended*. Then the show closes. |
| C14 | Start again and go a few slides on. **⋮ → Back to the first slide**. | It asks first, then goes to slide 1. |
| C15 | **⋮ → End the slideshow**. | It asks first, then the show ends. |
| C16 | Start again and turn the phone sideways (with auto-rotate on). | Two columns. Nothing overlaps or is cut off. |
| C17 | End the show. Change the text on slide 2, then start the show again. | The small pictures show your change. |
| C18 | During the show, switch to the editing window (**Alt + Tab**) and open **File → Save as**. Leave that box open and press **NEXT** on the phone. | Either NEXT works, or within about 10 seconds the phone says the program isn't answering. After you close the box, NEXT works and doesn't skip a slide. |

## Step 6. Other ways to connect (8 min)

Do as many as you can. Each network way needs **PuppeTier 1.1.0 or newer on both**.

**Before you start:** turn **Bluetooth off on the phone**, so you test one way at a time. On the phone tap **Wi-Fi, hotspot or USB cable**. The first time, **both screens show the same 4 digits**: check that they match and click **Allow**. Windows shouldn't ask about the firewall. Tell us if it does.

| # | Way | Do this | ✅ Expect |
|---|---|---|---|
| W1 | **The same Wi-Fi** | Put phone and laptop on the same home Wi-Fi. Tap the laptop's name on the phone. | It appears within about 5 seconds. Same 4 digits on both. After **Allow**, the remote opens with a Wi-Fi sign next to the name. |
| W2 | | Close PuppeTier on the phone and open it again. | It reconnects by itself, without asking. |
| W3 | **The phone's hotspot** | Turn on the hotspot on the phone. Join it on the laptop like any Wi-Fi. | The laptop appears on the phone and connects. *The laptop can't see the hotspot?* Set it to 2.4 GHz and tell us. |
| W4 | **USB cable** | Plug the phone into the laptop. Turn on **USB tethering** in the phone's hotspot settings. Turn Wi-Fi off on the laptop. | The laptop says *Ready on … USB cable* and connects. The phone still shows a Wi-Fi sign: that's normal. Turn tethering off afterwards. |
| W5 | **The laptop's hotspot** | Windows **Settings → Network & internet → Mobile hotspot**. Join it on the phone. | The laptop appears on the phone and connects. |
| W6 | **By address** | On the laptop open **Phone not showing up? Connect by address**. Type the address from the bottom of the phone's Wi-Fi screen. | The phone asks *… wants to connect*. Tap **Connect**. |
| W7 | **Guest, hotel, office or school Wi-Fi** | Only if you're near one: try W1 there. | It may not connect, because these often keep devices apart. The phone should say what to do instead. |
| W8 | **Switching by itself** | Turn Bluetooth back on and connect over it once. Stay on the same Wi-Fi. Start a show, then turn Bluetooth off on the phone. | It carries on over Wi-Fi within about 15 seconds, without asking. The show keeps running. |

The phone's hotspot and USB tethering can use your **mobile data** for the laptop's internet. Turn them off when you're done.

## Step 7. Other apps (3 min)

| # | Do this | ✅ Expect |
|---|---|---|
| D1 | Close PowerPoint or LibreOffice. Start a Google Slides or PDF slideshow on the laptop. | The phone says *Buttons press keys in Chrome* (or whatever app is in front). |
| D2 | **NEXT** and **BACK**. | The slides move. |
| D3 | *(Needs a second phone)* Present full screen in the browser and let a **second phone** ask to connect. | PuppeTier does **not** pop up over your slides. It asks when you leave full screen. |
| D4 | Open the test deck again, but keep the browser in front. | A switch appears at the top of the phone, e.g. *Impress \| Keys*. Each choice drives the right app. |

## Step 8. Break it (5 min)

Start the test deck's show first.

| # | Do this | ✅ Expect |
|---|---|---|
| E1 | Walk about 15 m away with the phone, then come back. | *Reconnecting…*, then connected again by itself. |
| E2 | Laptop: right-click PuppeTier's icon next to the clock → **Quit PuppeTier**. Start it again. | The phone reconnects within a few seconds. |
| E3 | Turn the phone's Bluetooth off, then on. | It reconnects by itself, or asks for Bluetooth and then finds the laptop. |
| E4 | Laptop: **Phones → Forget** your phone. Connect again. | The laptop asks for **Allow** again. |
| E5 | Lock the phone for a minute, then unlock it. | The slides didn't move. It's connected again within a few seconds. |
| E6 | Use another app for a minute, or take a call. Come back. | The same as E5. |
| E7 | Put the laptop to sleep for a minute and wake it. | The phone reconnects by itself. |
| E8 | *(VPN only)* Turn on the phone's VPN and try **W1**. | It may not find the laptop. The phone should say a VPN is on. Bluetooth still works. |

<details>
<summary><b>Extras, if you have time</b></summary>

| # | Do this | ✅ Expect |
|---|---|---|
| F1 | Connect a **second phone** while the first is connected. | The laptop asks to Allow it. Both can control the show. |
| F2 | Connect a phone and click **Block** on the laptop. | The phone says it's blocked. **Unblock** on the laptop lets it ask again. |
| F3 | **A computer without PuppeTier:** quit PuppeTier on the laptop, or use any computer with Bluetooth, Mac included. On the phone tap **Laptop without PuppeTier?** and follow the steps. Start the slideshow on the computer, then press NEXT and BACK. | The slides move. You don't get pictures or notes this way. If the phone says it can't be a keyboard, tell us the model. |
| F4 | Switch on **Start with Windows** in the laptop app and restart the laptop. | PuppeTier is next to the clock after you sign in. |
| F5 | When we tell you there's a new version, update both apps from inside the apps. | Both restart on the new version. The phone reconnects by itself. |
| F6 | Set the phone's text size to the largest and open the remote. | NEXT and BACK are whole and on screen. Nothing is cut off. |

</details>

---

## Step 9. Send the results

**Easiest:** copy this, fill it in and send it to the person who sent you here. Write ✅ or ❌ after each number and leave out what you skipped.

```
PuppeTier test report
Version (phone: ⋮ → About):
Phone + Android version:
Laptop + Windows version:
Presenting with: PowerPoint / LibreOffice / Google Slides / other

Install    A1 A2 A3 A4 A5:
Connect    B1 B2 B3 B4 B5:
Present    C1 C2 C3 C4 C5 C6 C7 C8 C9 C10 C11 C12 C13 C14 C15 C16 C17 C18:
Other ways W1 W2 W3 W4 W5 W6 W7 W8:
Other apps D1 D2 D3 D4:
Break it   E1 E2 E3 E4 E5 E6 E7 E8:
Extras tried:
Anything special (VPN, company laptop, large text, small screen...):

What went wrong (what you did → what you expected → what happened):

Anything slow, confusing or ugly? Would you use it for a real talk?
```

**Got a GitHub account?** Use the [report form](https://github.com/Sayandeep1013/PuppeTier/issues/new/choose) instead: **Test report** for all of it, **Bug** for one problem.

### How to report
For every ❌, a **screenshot or short video** helps most. For a problem on the laptop, also send its log:
1. Press **Win + R**.
2. Paste `%LOCALAPPDATA%\PuppeTier` and press Enter.
3. Send the file **`pptier.log`**.

The log lists connections and update checks. It has no slides, notes or window titles. It can contain your laptop's address on your own Wi-Fi, like 192.168.1.23.

### Start over, or remove it
- **Ask for Allow again:** click **Forget** next to the phone on the laptop.
- **A fresh phone app:** on the phone, **Settings → Apps → PuppeTier → Storage → Clear data**.
- **Remove PuppeTier:** see [Remove PuppeTier](GUIDE.md#10-remove-puppetier).

More questions? The [user guide](GUIDE.md) explains every screen, and [answers the usual ones](GUIDE.md#11-can-i-questions-and-answers).
