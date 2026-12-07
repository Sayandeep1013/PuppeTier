# PPTier: your Android phone as a presentation remote

```
 Android phone ── Wi-Fi ──▶ Laptop (PPTier helper) ──▶ PowerPoint  or  interactive slides
   (the app)                                                │
                                                            └── HDMI cable / casting ──▶ TV or projector
```

- **The laptop** runs the presentation and shows it on the TV, exactly like a normal talk.
- **The PPTier helper** is a small program on the laptop. It waits for your phone.
- **The app** on your phone sends "next", "back", "go to slide 7"… over Wi-Fi to the helper. The helper moves the slides in about a tenth of a second.
- The TV is only a screen. The phone never talks to the TV.

## Two kinds of slides (switch any time in the app)

| | **PowerPoint** | **Interactive** |
|---|---|---|
| What it is | Your normal `.pptx` files | Slides from `laptop/slides.json` (the reel style) |
| On your phone | Slide number, slide pictures, notes, animation steps, timer | Same, plus the poll answers and a live countdown |
| On the TV | Your PowerPoint, unchanged | A/B/C/D voting, 10-second countdown, answer reveal, lines appearing one by one |
| Needs | Windows laptop with PowerPoint | Any laptop with a browser |

## Using it

**Once, on the laptop:** install [Node.js](https://nodejs.org) (the LTS version).

**Every talk:**
1. On the laptop, open a terminal in the `laptop` folder and run `node server.js`. Keep that window open: it shows the **PIN**.
   The first time, Windows asks whether Node may use the network. Allow **Private networks**.
2. Connect the laptop to the TV or projector (HDMI or casting).
3. Open the slides:
   - **PowerPoint:** open your `.pptx`. You can start the slideshow from the phone.
   - **Interactive:** open `http://localhost:3000` in the browser and press **F** for fullscreen.
4. Open **PPTier** on your phone (same Wi-Fi). Your laptop appears by itself. Tap it, type the PIN once, and you're in.

**The phone app:**
- Big **NEXT** and **BACK** buttons that react the moment you touch them
- **Volume down = next, volume up = back**, so you can present without looking at the phone (turn this off in the ⋮ menu)
- **Blank** button: blacks out the TV
- A strip of slides: tap one to preview it, tap it again to show it to everyone
- Talk timer, your speaker notes, and "next press shows…"
- The screen stays on, and a Bluetooth clicker paired to the phone also works

**If the phone doesn't find the laptop:** venue Wi-Fi often blocks devices from seeing each other. Turn on your **phone's hotspot**, connect the laptop to it, and run the helper again. You can also type the address the helper shows into the app.

## Writing interactive slides

Edit `laptop/slides.json`. The TV updates as soon as you save.

| type | fields | NEXT presses |
|---|---|---|
| `title` | `kicker`, `title`, `subtitle` | 0 |
| `statement` | `kicker`, `text`, `sub` | 0 |
| `stats` | `kicker`, `title`, `items: [{big, small}]` | one per item |
| `list` | `kicker`, `title`, `items: ["…"]` | one per item |
| `poll` | `kicker`, `question`, `prompt`, `options` (2–4), `answer` (0 = A), `seconds`, `reveal: {caption, image}` | 3: answers → countdown → reveal |
| `image` | `image`, `caption` | 0 |

Every slide can have `notes`, which appear only on your phone. Put pictures in `laptop/public/media/` and refer to them as `/media/photo.jpg`.

## Project layout

- `laptop/`: the helper (`server.js`), the PowerPoint bridge (`ppt.js` + `ppt-helper.ps1`) and the interactive slides (`public/`). No `npm install` needed.
- `android/`: the phone app (Kotlin, Jetpack Compose, Material 3 Expressive).
- `.github/workflows/android.yml`: GitHub builds the APK on every push, so nothing heavy runs on your laptop.
