# Test PuppeTier

Thanks for helping! The main checks take about **30 minutes**. Go through them in order and note **✅ / ❌** for each, then [send the results](#how-to-report). Short on time? Do **A, B, C and one way from W**.

New to PuppeTier? The [user guide](GUIDE.md) explains every screen. You don't need to read it first.

## You need

- A **Windows 10 or 11 laptop** (or desktop PC). Bluetooth helps, but PuppeTier also works without it: see [W](#w-other-ways-to-connect-8-min).
- An **Android phone**, version 8 or newer.
- **The same PuppeTier version on both**, 1.1.0 or newer. Older versions only connect over Bluetooth.
- A presentation with **at least 5 slides**, with speaker notes on a couple of them. PowerPoint or **LibreOffice Impress** (free from libreoffice.org) both work. A deck with animations is a bonus.
- Optional: a Google Slides deck, and a second phone.

Write down before you start:
- **Phone model** and Android version (*Settings → About phone*).
- **Laptop model** and Windows version (press **Win + R**, type `winver`).

### Which devices we're looking for

PuppeTier has been tried by hand on only one phone (Nothing, Android 17) and one laptop (Windows 11), plus simulated phones and online test PCs. Every other combination is new to us, so a short test on something unusual is worth more than a long one on something common. If you have one of these, tell us first what happened with it:

| Device | Why |
|---|---|
| **Samsung** phone | *Auto Blocker* stops the install until you switch it off. |
| **Xiaomi / Redmi / POCO, Oppo / Realme / OnePlus, Vivo** | Strict battery saving may cut the connection. Some can't act as a Bluetooth keyboard. |
| **Motorola, Huawei, Sony, Fairphone** | Some can't act as a Bluetooth keyboard. |
| **Pixel 6 or newer** | Its USB cable connection is a newer kind. |
| **An old or small phone** (Android 8 to 11), or one with **large text** | Needs Location for Bluetooth. Text may not fit. |
| **Laptop with real Microsoft PowerPoint** | Our biggest gap: PowerPoint is only checked on paper so far. |
| **Small 1366×768 laptop, or Windows set to 150% size** | Does the whole window fit? |
| **Windows 10**, an **ARM (Snapdragon) laptop**, or a **desktop PC without Bluetooth** | Different Bluetooth, or none. |
| **Company or school laptop**, or a **VPN** on either device | Company rules, firewalls and VPNs can block things. |

---

## A. Install (5 min)

Download both apps from **https://github.com/Sayandeep1013/PuppeTier/releases/latest**. Full steps are in [Install](GUIDE.md#2-install).

| # | Do this | ✅ Expect |
|---|---|---|
| A1 | Laptop: download `PuppeTier.exe`, put it on the Desktop and double-click it. If you see "Windows protected your PC", click **More info → Run anyway**. If there is no *Run anyway*, stop and tell us: see [Windows won't run it](GUIDE.md#windows-wont-run-puppetierexe). | A window opens with a two-word name (e.g. *Orange Guava*) and a green dot with **Ready**. The whole window fits on the screen, close button included. |
| A2 | Phone: download and install `PuppeTier-Android.apk`. Allow *Install unknown apps* when asked. If **Play Protect** asks, tap **Scan app**, then **Install**. Samsung: first switch off **Settings → Security and privacy → Auto Blocker**, and switch it back on afterwards. | The app installs. |
| A3 | Open PuppeTier on the phone. Allow *Nearby devices* (on Android 8 to 11: *Location*, and switch Location on), and turn Bluetooth on if asked. | The phone shows its own name (e.g. *Green Radish*) with a slowly pulsing shape. |
| A4 | Look at the whole home screen on the phone, and at **Ways to connect** on the laptop. | Phone: **Wi-Fi, hotspot or USB cable** and **Laptop without PuppeTier?** are both there, even with Bluetooth off. Laptop: both **Bluetooth** and **Wi-Fi, hotspot or USB cable** are in view without scrolling, each saying if it's ready. |
| A5 | On the laptop, click **Wi-Fi, hotspot or USB cable**. Try its buttons (*Wi-Fi settings*, *Join it*, *Turn it on*). | It opens and explains the same Wi-Fi, your phone's hotspot, a USB cable and this laptop's hotspot. Each button opens the right Windows settings page. Without Bluetooth, it's already open after a few seconds. |

## B. Connect over Bluetooth (3 min)

No Bluetooth on the laptop? Skip to [W](#w-other-ways-to-connect-8-min), then come back for C.

| # | Do this | ✅ Expect |
|---|---|---|
| B1 | Look at **Laptops nearby** on the phone. | The laptop's name appears within ~5 seconds. |
| B2 | Tap it. | The phone says *Click Allow on …*. The laptop shows *"… wants to control your slides"*. |
| B3 | Click **Allow** on the laptop. | The phone switches to the remote. The laptop says **Connected to …**. |
| B4 | Close the laptop window with **X**. | PuppeTier keeps running in the tray, near the clock. The phone stays connected. |
| B5 | Swipe PuppeTier away on the phone (close it fully), then open it again. | It reconnects by itself, with no Allow this time. |

## W. Other ways to connect (8 min)

Do as many as you can. Over each of these the laptop asks to **Allow** once more, and **both screens show the same 4 digits**. Windows shouldn't show a firewall question: tell us if it does.

To test one way at a time, turn **Bluetooth off on the phone** first. On the phone, tap **Wi-Fi, hotspot or USB cable**. That screen explains each way too, and so does **Wi-Fi, hotspot or USB cable** on the laptop.

| # | Do this | ✅ Expect |
|---|---|---|
| W1 | **Same Wi-Fi:** phone and laptop on the same home Wi-Fi. Tap the laptop's name. | The laptop appears within ~5 seconds. Both screens show the same 4 digits. After **Allow**, the remote opens, with a Wi-Fi sign next to the laptop's name. |
| W2 | Close PuppeTier on the phone and open it again. | It reconnects by itself, with no question. |
| W3 | **The phone's hotspot:** turn it on, and join it on the laptop like any Wi-Fi. | The laptop appears on the phone and connects. *Laptop can't see the hotspot?* Set it to 2.4 GHz and note that. |
| W4 | **USB cable:** plug the phone into the laptop and turn on **USB tethering** on the phone. Turn Wi-Fi off on the laptop to be sure. | The laptop says *Ready on USB cable* and connects. Turn tethering off again afterwards. |
| W5 | **The laptop's hotspot** (Windows Settings → Network & internet → Mobile hotspot). Join it on the phone. | The laptop appears on the phone and connects. |
| W6 | **By address:** on the laptop, open **Phone not showing up? Connect by address**, and type the address the phone shows at the bottom of its Wi-Fi screen. | The phone asks *… wants to connect*. Tap **Connect**. |
| W7 | **Guest, hotel, office or university Wi-Fi**, if you're near one. | These often keep devices apart, so it may not connect. The phone should say what to do instead. Tell us which it was. |
| W8 | **Switching by itself:** with the phone allowed over both Bluetooth and Wi-Fi, start a show, then turn Bluetooth off on the phone. | It reconnects over Wi-Fi within about 15 seconds, with no question on the laptop. The show keeps running. |

## C. Present with PowerPoint or Impress (7 min)

Open your deck on the laptop, but **don't** start the slideshow.

| # | Do this | ✅ Expect |
|---|---|---|
| C0 | *(PowerPoint)* Open a deck you got by **email or download**. | The phone and the laptop app both say to click **Enable Editing**. After that, C1 works. |
| C1 | Look at the phone. | The app name and file name, a picture of slide 1, *1 / N*, your notes, and a strip of slide pictures. |
| C2 | Tap **Start slideshow**. | The show starts on the laptop. The phone says *Live on the big screen* and the timer runs. |
| C3 | **NEXT** three times, then **BACK** once. | The laptop follows instantly, every time. The picture, number, title and notes on the phone follow too. |
| C4 | Press **volume down**, then **volume up**. | The same as NEXT and BACK. |
| C5 | In the strip, tap a slide **once**. | It previews on the phone only. The big screen doesn't change. |
| C6 | Tap **Show everyone**. | The big screen jumps to that slide. |
| C7 | Tap the **eye** button, then tap it again. | The big screen goes black, then comes back. |
| C8 | Tap the notes card. | The notes hide. Tap again and they show. |
| C9 | **⋮ → Back to the first slide**. | It asks first. Confirm, and it goes to slide 1. |
| C10 | Go to the last slide and press **NEXT**, then **NEXT** again. | First: *Nothing: the slideshow has ended*. Second: the show closes. |
| C11 | Start again, then **⋮ → End the slideshow**. | It asks first, then the show ends. |
| C12 | *(Animations only)* On a slide with animations, press **NEXT**. | Animations play one at a time. The phone shows *2 of 4 animations on this slide*. |
| C13 | Turn the phone sideways. | The remote rearranges into two columns. Nothing overlaps or gets cut off. |
| C14 | *(Animations only)* Put animations on the **last** slide and press **NEXT** there. | Every animation plays first. Only then does the show end. |
| C15 | Hide a slide in PowerPoint/Impress (right-click → *Hide slide*), save, and present past it. | The show skips it, and the phone never says it's next. In the strip it's marked *Hidden*. |
| C16 | Change a slide, start the show and look at the strip. | The pictures show your change. |
| C17 | In the middle of a show, leave a pop-up open on the laptop (e.g. *Save as*), then press **NEXT**. | The phone says the program isn't answering and to close the pop-up. After closing it, NEXT works again, and doesn't jump two slides. |

## D. Other apps (3 min)

| # | Do this | ✅ Expect |
|---|---|---|
| D1 | Close PowerPoint/Impress. Start a Google Slides (or PDF) slideshow on the laptop. | The phone says *Buttons press keys in Chrome* (or your browser). |
| D2 | **NEXT** and **BACK**. | The slides move. |
| D3 | Present full screen in the browser, with your phone connected. Let a **second phone** ask to connect. | PuppeTier's window does **not** pop up over your slides. It asks when you leave full screen. |
| D4 | Open a deck in Impress/PowerPoint again, but keep the browser in front. | An **Impress \| Keys** switch appears at the top of the phone. Each choice drives the right app. |

## E. Recovering (3 min)

| # | Do this | ✅ Expect |
|---|---|---|
| E1 | Walk about 15 m away with the phone, then come back. | *Reconnecting…*, then connected again by itself. |
| E2 | Laptop: right-click the tray icon → **Quit PuppeTier**. Start it again. | The phone reconnects within a few seconds. |
| E3 | Turn the phone's Bluetooth off, then on. | The phone asks for Bluetooth, then finds the laptop again. |
| E4 | Laptop: **Phones → Forget** your phone. Connect again from the phone. | The laptop asks for **Allow** again. |
| E5 | Press the phone's power button during a show, wait a minute, then unlock it. | The slides stay where they were. The phone is connected again within a few seconds. |
| E6 | Switch to another app for a minute, then come back. Do the same with a phone call, if you can. | The same as E5. |
| E7 | Put the laptop to sleep, wait a minute and wake it. | The phone reconnects by itself. |
| E8 | *(VPN only)* Turn on the phone's VPN and try **W1**. | It may not find the laptop. The phone should say a VPN is on. Bluetooth still works. |

## F. Optional extras

| # | Do this | ✅ Expect |
|---|---|---|
| F1 | **Second phone:** connect it while the first one is connected. | The laptop asks to Allow it. Both phones can control the show. |
| F2 | **Block:** connect a phone and click **Block** on the laptop. | The phone says it's blocked. **Unblock** on the laptop lets it ask again. |
| F3 | **Laptop without PuppeTier:** quit PuppeTier on the laptop, or use any other computer with Bluetooth (Mac and Chromebook included). Phone home screen → **Laptop without PuppeTier?** Pair, start the slideshow on the computer, then press NEXT and BACK. | The slides move. If the phone says it can't be a keyboard, note the phone's model. |
| F4 | **Start with Windows:** switch it on in the laptop app, then restart the laptop. | PuppeTier is in the tray after sign-in. |
| F5 | **Updates:** when we tell you a new version is out, update both apps **from inside the apps** (see [Updates](GUIDE.md#8-updates)). | Both restart on the new version. The phone reconnects by itself. |
| F6 | **Large text:** set the phone's font size to the largest and open the remote. | NEXT and BACK are whole and on screen. Nothing is cut off. |

## Also tell us

- Anything that felt **slow**, **confusing** or **ugly**. Screenshots are great.
- Any text that's **cut off** or **overlapping** on your phone.
- Whether you'd actually use it for a real talk, and what's missing.

---

## How to report

**Easiest:** copy the template below into a message to the person who sent you PuppeTier.

**With a GitHub account:** open an issue at https://github.com/Sayandeep1013/PuppeTier/issues/new/choose. Pick **Test report** for the full checklist, or **Bug** for one problem.

```
PuppeTier test report
Version (phone ⋮ → About):
Phone + Android version:
Laptop + Windows version:
Presentation app: PowerPoint / Impress / Google Slides / other

A1 A2 A3 A4 A5:
B1 B2 B3 B4 B5:
W1 W2 W3 W4 W5 W6 W7 W8:
C0 C1 C2 C3 C4 C5 C6 C7 C8 C9 C10 C11 C12 C13 C14 C15 C16 C17:
D1 D2 D3 D4:
E1 E2 E3 E4 E5 E6 E7 E8:
Extras tried:
Anything special about your devices (VPN, company laptop, big text, small screen...):

What went wrong (what you did → what you expected → what happened):

Anything slow, confusing or ugly:
```

**For a problem on the laptop, attach its log:**
1. Press **Win + R**.
2. Paste `%LOCALAPPDATA%\PuppeTier` and press Enter.
3. Send the file **`pptier.log`**.

It records connections and update checks: no slides, notes or window titles. It can contain your laptop's address on your own Wi-Fi (like 192.168.1.23).

## Start over

- **Laptop:** **Forget** a phone to make it ask for Allow again.
- **Phone:** **App info → Storage → Clear data** gives the phone a fresh name and forgets laptops.
- To remove PuppeTier completely, see [Remove PuppeTier](GUIDE.md#10-remove-puppetier).
