# PPTier for Windows + phone link (spec)

> The first design, from before the rename to PuppeTier. The network link (Wi-Fi, hotspot, USB) came later: see [wifi-link.md](wifi-link.md).

Requested 2026-12-07: "make a windows exe too, connect both apps together, more granular control".

## How the two apps connect

**Bluetooth Low Energy, with no Windows pairing.** The laptop app advertises a PPTier service. The phone app scans for that service and connects to it directly.

- No Wi-Fi and no network password needed.
- No Windows "Add device" or "Unknown device" step.
- No pairing code.
- Checked on the test laptop: its Bluetooth adapter supports the role this needs (LE peripheral).

## Trust

- Each side shows a friendly name: the phone "Jade Peach", the laptop e.g. "Blue Kiwi". The names match on both screens.
- The first time a phone connects, the laptop asks: **"Jade Peach wants to control your slides. Allow / Block"**. Meanwhile the phone says "Click Allow on Blue Kiwi". The laptop remembers the answer.
- Only allowed phones can send commands or see slide content.

## What the laptop app controls

1. **PowerPoint** (through its automation interface):
   - Start the show from the beginning or from the current slide, next/back including animation steps, go to any slide, blank, end.
   - Slide titles, speaker notes, slide pictures, and click progress, all sent to the phone.
2. **Anything else** (Google Slides, PDF, Canva, Keynote on the web): presentation keys are sent to the window in front, and the phone shows which window that is.

## Laptop app (PPTier.exe)

- One file. Double-click to run, no installer, built free on GitHub Actions.
- A Windows 11-style window showing:
  - the laptop's name and its colour shape
  - Bluetooth status
  - the PowerPoint status
  - connected phones, each with an Allow/Block prompt and a Forget option
- Closing the window keeps PPTier running in the tray. Optional "Start with Windows".
- Windows SmartScreen will warn on first run, because the file isn't code-signed (signing costs money).

## Phone app

- **Home screen:** "Laptops with PPTier nearby". It lists the laptop names found by Bluetooth scan. Tap one to connect.
- **Repeat use:** the last laptop reconnects by itself.
- **Fallback:** "No PPTier on this laptop?" opens Bluetooth keyboard mode (the existing clicker).
- **Advanced:** the menu still offers Wi-Fi by address.
- **Remote screen:** the existing remote screen, fed by the Bluetooth link. A window-control card replaces slide info when PowerPoint isn't open.
- **Hero shape:** rebuilt with calmer, layered Material 3 Expressive shapes, matching the phone's name colour.

## Protocol (Bluetooth LE)

**Service** `6b1f0001-5d2a-4a5e-9e3c-707074696572` has three characteristics:

| Characteristic | UUID | Properties | Carries |
|---|---|---|---|
| info | `…0002…` | read | `{"app":"pptier","v":1,"name","color","pc"}` |
| command | `…0003…` | write | phone → laptop JSON |
| events | `…0004…` | notify | laptop → phone frames |

**Phone → laptop messages (JSON):**
- `{"t":"hello","id","name","device"}`
- `{"t":"cmd","rid","cmd",…}`
- `{"t":"thumb","slide"}`

**Laptop → phone frames:**
- Header: `[kind][flags]` followed by the payload. `kind` 1 = JSON, 2 = picture. Flag bit 0 = last chunk.
- JSON messages:
  - `auth` `{state: ok|pending|denied}`
  - `view`: the same shape as the Wi-Fi helper's view. `slides` is sent only when the deck changes.
  - `res` `{rid, error}`
- Picture payload: `[slide u16][keyLen u8][key][jpeg]`.

## Not in this version

- The interactive web deck (polls, countdowns) stays in the Wi-Fi helper.
- Mac app.
- Code signing.
