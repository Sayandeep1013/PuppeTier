# PuppeTier: your Android phone as a presentation remote

```
 Android phone ── Bluetooth ──▶ Laptop (PuppeTier for Windows) ──▶ PowerPoint, LibreOffice Impress,
   (PuppeTier app)                                                  Google Slides, Canva, PDFs…
                                                                        │
                                                                        └── HDMI / casting ──▶ TV or projector
```

You present from the laptop as usual. Your phone becomes the remote. No Wi-Fi needed, and no Bluetooth pairing.

## Two apps, one name

| | **PuppeTier for Android** | **PuppeTier for Windows** |
|---|---|---|
| File | `PuppeTier-Android.apk` | `PuppeTier.exe` (one file, nothing to install) |
| Built by | GitHub Actions: *Build Android app* | GitHub Actions: *Build Windows app* |
| Gets a name like | **Jade Peach** | **Orange Guava** |

## How it works

1. **Laptop:** double-click `PuppeTier.exe`. It shows its name, e.g. **Orange Guava**, and sits in the tray.
2. **Phone:** open PuppeTier. "Orange Guava" appears by itself. Tap it.
3. **First time only:** the laptop asks *"Jade Peach wants to control your slides"*. Click **Allow**.
4. From then on the phone reconnects by itself whenever both apps are open.

## What the phone controls

| On the laptop | What you get on the phone |
|---|---|
| **PowerPoint** or **LibreOffice Impress** with a deck open | Start, Next/Back, slide pictures, speaker notes, "next slide" preview, jump to any slide, blank screen, end. PowerPoint also shows animation steps. |
| **Anything else** (Google Slides, Canva, PDFs, Keynote on the web…) | Next/Back are sent as arrow keys to the app in front on the laptop. |

When a deck is open *and* you're in a browser, the phone shows **Buttons control: Impress | Keys** so you can pick.

**Phone app features:**
- Big **NEXT** and **BACK** buttons that react the moment you touch them.
- **Volume down = next, volume up = back** (switch off in the ⋮ menu).
- **Blank** button that blacks out the TV.
- A slide strip: tap a slide to preview it, tap again to show it to everyone.
- Talk timer.

**Laptop without PuppeTier?** On the phone's home screen tap *Laptop without PuppeTier?* to use the phone as a Bluetooth keyboard instead. It needs a one-time Bluetooth pairing.

## Testing with friends

See [docs/TESTING.md](docs/TESTING.md) for the full step-by-step test, and [docs/LATER.md](docs/LATER.md) for what's still to do.

## Project layout

- `windows/PPTier/`: PuppeTier for Windows (WPF, .NET 10). Bluetooth LE server, PowerPoint and Impress control, keys mode.
- `android/`: PuppeTier for Android (Kotlin, Jetpack Compose, Material 3 Expressive).
- `laptop/`: the older Wi-Fi helper (`node server.js`) with interactive web slides (polls, countdowns). On the phone it's under ⋮ → *Connect over Wi-Fi (advanced)*.
- `docs/specs/`: design notes.
- `.github/workflows/`: GitHub builds both apps on every push, so nothing heavy runs on your laptop.
