# Test PuppeTier

Thanks for helping! This takes about **20 minutes**. Go through the checks in order and note **✅ / ❌** for each, then [send the results](#how-to-report).

New to PuppeTier? The [user guide](GUIDE.md) explains every screen. You don't need to read it first.

## You need

- A **Windows 10 or 11 laptop** with Bluetooth.
- An **Android phone**, version 8 or newer.
- A presentation with **at least 5 slides**, with speaker notes on a couple of them. PowerPoint or **LibreOffice Impress** (free from libreoffice.org) both work. A deck with animations is a bonus.
- Optional: a Google Slides deck, and a second phone.

Write down before you start:
- **Phone model** and Android version (*Settings → About phone*).
- **Laptop model** and Windows version.

---

## A. Install (5 min)

Download both apps from **https://github.com/Sayandeep1013/PuppeTier/releases/latest**. Full steps are in [Install](GUIDE.md#2-install).

| # | Do this | ✅ Expect |
|---|---|---|
| A1 | Laptop: download `PuppeTier.exe`, put it on the Desktop and double-click it. If you see "Windows protected your PC", click **More info → Run anyway**. | A window opens with a two-word name (e.g. *Orange Guava*) and **Ready · phones nearby can see this laptop**. |
| A2 | Phone: download and install `PuppeTier-Android.apk`. Allow *Install unknown apps* when asked. If **Play Protect** asks, tap **Scan app**, then **Install**. | The app installs. |
| A3 | Open PuppeTier on the phone. Allow *Nearby devices*, and turn Bluetooth on if asked. | The phone shows its own name (e.g. *Green Radish*) with a slowly pulsing shape. |

## B. Connect (3 min)

| # | Do this | ✅ Expect |
|---|---|---|
| B1 | Look at **Laptops nearby** on the phone. | The laptop's name appears within ~5 seconds. |
| B2 | Tap it. | The phone says *Click Allow on …*. The laptop shows *"… wants to control your slides"*. |
| B3 | Click **Allow** on the laptop. | The phone switches to the remote. The laptop says **Connected to …**. |
| B4 | Close the laptop window with **X**. | PuppeTier keeps running in the tray, near the clock. The phone stays connected. |
| B5 | Swipe PuppeTier away on the phone (close it fully), then open it again. | It reconnects by itself, with no Allow this time. |

## C. Present with PowerPoint or Impress (7 min)

Open your deck on the laptop, but **don't** start the slideshow.

| # | Do this | ✅ Expect |
|---|---|---|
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

## D. Other apps (3 min)

| # | Do this | ✅ Expect |
|---|---|---|
| D1 | Close PowerPoint/Impress. Start a Google Slides (or PDF) slideshow on the laptop. | The phone says *Buttons press keys in Chrome* (or your browser). |
| D2 | **NEXT** and **BACK**. | The slides move. |
| D3 | Open a deck in Impress/PowerPoint again, but keep the browser in front. | An **Impress \| Keys** switch appears at the top of the phone. Each choice drives the right app. |

## E. Recovering (3 min)

| # | Do this | ✅ Expect |
|---|---|---|
| E1 | Walk about 15 m away with the phone, then come back. | *Reconnecting…*, then connected again by itself. |
| E2 | Laptop: right-click the tray icon → **Quit PuppeTier**. Start it again. | The phone reconnects within a few seconds. |
| E3 | Turn the phone's Bluetooth off, then on. | The phone asks for Bluetooth, then finds the laptop again. |
| E4 | Laptop: **Phones → Forget** your phone. Connect again from the phone. | The laptop asks for **Allow** again. |

## F. Optional extras

| # | Do this | ✅ Expect |
|---|---|---|
| F1 | **Second phone:** connect it while the first one is connected. | The laptop asks to Allow it. Both phones can control the show. |
| F2 | **Block:** connect a phone and click **Block** on the laptop. | The phone says it's blocked. **Unblock** on the laptop lets it ask again. |
| F3 | **Bluetooth keyboard:** phone home screen → **Laptop without PuppeTier?** Pair with any laptop, Mac included. | NEXT/BACK move the slides as arrow keys. |
| F4 | **Start with Windows:** switch it on in the laptop app, then restart the laptop. | PuppeTier is in the tray after sign-in. |
| F5 | **Updates:** when we tell you a new version is out, update both apps **from inside the apps** (see [Updates](GUIDE.md#8-updates)). | Both restart on the new version. The phone reconnects by itself. |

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

A1 A2 A3:
B1 B2 B3 B4 B5:
C1 C2 C3 C4 C5 C6 C7 C8 C9 C10 C11 C12 C13:
D1 D2 D3:
E1 E2 E3 E4:
Extras tried:

What went wrong (what you did → what you expected → what happened):

Anything slow, confusing or ugly:
```

**For a problem on the laptop, attach its log:**
1. Press **Win + R**.
2. Paste `%LOCALAPPDATA%\PuppeTier` and press Enter.
3. Send the file **`pptier.log`**.

It records connections and update checks: no slides, notes or window titles.

## Start over

- **Laptop:** **Forget** a phone to make it ask for Allow again.
- **Phone:** **App info → Storage → Clear data** gives the phone a fresh name and forgets laptops.
- To remove PuppeTier completely, see [Remove PuppeTier](GUIDE.md#10-remove-puppetier).
