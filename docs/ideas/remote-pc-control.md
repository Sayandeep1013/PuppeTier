# Idea: PuppeTier as a full PC remote (trackpad and keyboard)

*Scratch notes for the next session, written 2026-12-08. Nothing here is built yet.*

## Short answer: yes, PuppeTier is a good base for this

Most of the hard, boring parts already exist and work on real hardware:

| Already built | Why it matters for a PC remote |
|---|---|
| **A Bluetooth LE link with no pairing** (phone → laptop app) | No Wi-Fi to share and nothing to type. Most rivals need both phone and PC on the same Wi-Fi. |
| **Trust: Allow / Block / Forget per phone** | Remote input is powerful. The "only phones you allowed" rule is already in place. |
| **The laptop app already types keys into the app in front** (keys mode) | The same Windows input path (`SendInput`) also moves the mouse, clicks, scrolls and types text. |
| **A Bluetooth keyboard mode** (the phone acts as a real Bluetooth keyboard) | Add a mouse to that and it works on **any** computer with nothing installed: Windows, Mac, Linux, Chromebook, even a smart TV. |
| **Signed self-updating apps, CI builds, releases** | New modes ship to existing users with one tap. |
| **A Material 3 Expressive phone UI and a Fluent laptop UI** | The look is done. New screens reuse the same parts. |

What's missing is the **fast input channel** (see the risks below) and the new phone screens.

## What it could become

"PuppeTier: your phone drives your laptop." Slides stay the headline feature, with more modes next to it:

1. **Slides** (today): next and back, slide pictures, notes.
2. **Trackpad**: the phone screen is a laptop trackpad.
   - One finger moves.
   - Tap clicks, two-finger tap right-clicks, tap-and-drag drags.
   - Two fingers scroll, pinch zooms (Ctrl + wheel).
   - Three-finger swipes switch apps and desktops.
3. **Keyboard**: type with the phone's own keyboard, in any language, including voice typing.
   - A row of extra keys: Esc, Tab, Ctrl, Alt, Shift, Win, arrows, F1–F12.
   - Sticky modifiers, so Ctrl then C works as Ctrl+C.
4. **Media and shortcuts**:
   - Play/pause, volume, mute and brightness.
   - Lock the PC, show the desktop, screenshot.
   - Custom buttons ("open Zoom", "mute mic").
5. **Laser pointer** (a bridge feature that helps presenters right away): move the phone in the air and a pointer dot moves on the slide, using the phone's gyroscope.

## How it would work (first sketch)

### A fast input channel next to the slide channel

The slide link sends JSON in 179-byte chunks with an answer per command. That's fine for "next slide", but far too heavy for a trackpad sending ~100 moves a second.

Plan:
- Add a new characteristic, **`…0005…` "input"**, using *write without response* and tiny binary packets:
  - `move dx dy` (2 + 2 bytes)
  - `buttons mask`
  - `scroll dx dy` (fine-grained)
  - `key vk down/up`
  - `text utf-8`
  - `gesture id`
- Merge movement on the phone: send at most one move per ~8–15 ms, adding up the small finger moves in between.
- Ask Android for the fastest Bluetooth timing while the trackpad is open (`requestConnectionPriority(HIGH)`, about 7.5–15 ms between packets). Go back to the battery-saving setting when it closes.
- Number every packet, so the laptop can drop old ones after a hiccup instead of replaying a burst.

### On the laptop

- Inject input with `SendInput`:
  - relative mouse moves
  - fine scroll (`MOUSEEVENTF_WHEEL`/`HWHEEL` with deltas below 120 for smooth scrolling)
  - keys, and text via `KEYEVENTF_UNICODE`
- Pointer acceleration on the phone side, so it feels like a real trackpad: slow moves are precise, fast flicks cross the screen.
- A visible "**Green Radish is controlling this PC**" badge, with a one-click **Stop**.

### On the phone

- The trackpad screen is a full-screen touch surface with a small bar for left click, right click and the keyboard.
- Keyboard: a hidden text field opens the system keyboard. Typed text streams to the PC, and Backspace and Enter map to keys.
- Haptics on click and scroll steps, the same feel as the NEXT button.

### No laptop app? Bluetooth mouse fallback

Android's Bluetooth HID can describe a **keyboard and mouse together**. Extend the existing keyboard descriptor with a mouse part, and trackpad mode works on Macs, Chromebooks and PCs with nothing installed. It's a little slower, and there are no media or "lock PC" extras.

## Risks and hard parts (check these first)

| Risk | Notes |
|---|---|
| **Smoothness over Bluetooth LE** | Unknown on cheap laptop Bluetooth chips. **Spike first:** a test page that streams moves and measures delay and jitter on the test laptop and phone. If BLE isn't smooth enough, add an optional Wi-Fi channel (UDP on the same network) for the trackpad only. |
| **Admin windows and the lock screen** | Windows blocks a normal app from controlling admin windows (UAC prompts, Task Manager), the lock screen and the Ctrl+Alt+Del screen. Getting around this needs a signed app installed in Program Files with a special permission (`uiAccess`), which ties in with paid code signing (see [LATER.md](../LATER.md)). Version 1 can just say "this window can't be controlled from the phone". |
| **Security** | Anyone who's allowed can control the whole PC, not just slides. Ask separately: *"Allow Green Radish to control the mouse and keyboard?"* Show the on-screen badge with Stop, and keep a log of sessions. |
| **Battery** | The fast Bluetooth timing drains both batteries. Only use it while the trackpad screen is open. |
| **Play Store** | No problem expected: the app controls a PC, not the phone, so it doesn't need Android's Accessibility permission. |
| **Mac laptops** | A Mac app is a separate project (input injection there needs the *Accessibility* permission). Until then, the Bluetooth HID fallback covers Macs. |

## Competition

Unified Remote, KDE Connect, Remote Mouse and Logitech's apps.
- Most need both devices **on the same Wi-Fi** and a separate server installed.
- Several are ad-supported or paid.

PuppeTier's angle:
- **Bluetooth, no Wi-Fi.** Works in conference rooms, classrooms and on hotel Wi-Fi with "client isolation".
- **No pairing.**
- **Presentation-first.**
- **Free and clean.**

## Suggested order

1. **Spike (½ day):** an input characteristic plus a test screen that streams moves. Measure delay and smoothness on real hardware. Go or no-go for BLE-only.
2. **Trackpad v1:** move, click, right-click, scroll and drag, with the "controlling this PC" badge and the separate Allow.
3. **Keyboard v1:** text, the extra-keys row and shortcuts.
4. **Media and shortcut buttons.**
5. **Laser pointer** (gyroscope), which also improves the slides mode.
6. **Bluetooth HID mouse fallback** (no laptop app needed).
7. *Later:* Wi-Fi fast path, Mac app, multi-monitor awareness.

## Questions to decide next session

- Keep the name **PuppeTier**? A puppet controlled by strings fits a PC remote well.
- One app with modes (Slides / Trackpad / Keyboard tabs) or a separate app? **Suggested:** one app, Slides first.
- Should trackpad mode need its own Allow on the laptop? **Suggested:** yes.
- Is the laser pointer worth doing early, since it helps the presentation crowd straight away?
- Free forever, or a paid "Pro" for the PC-remote modes to fund code signing and Play fees?
