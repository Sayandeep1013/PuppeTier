# Bluetooth pairing flow (spec)

Approved 2026-12-07. Goal: a non-technical presenter connects their phone to any laptop as a clicker with no install, no Wi-Fi, and no confusing device lists.

## 1. Friendly name

- On first launch the phone gets a name made of a colour and a fruit or vegetable, e.g. **Red Tomato**, **Green Chili**, **Golden Mango**. It is stored and never changes.
- The colour word sets the badge colour on the phone, so the name reads as an identity: a morphing shape in that colour with the name next to it.
- The laptop sees **`PPTier · <Name>`** (e.g. `PPTier · Red Tomato`).

## 2. Temporary Bluetooth rename

Android only lets the laptop see that name if the phone's Bluetooth name changes, so:

- **When pairing starts** (either flow): save the current name (e.g. `Rein's Nothing`) once, then set the name to `PPTier · <Name>`.
- **Restore the saved name** when any of these happens:
  - pairing succeeds (the laptop connects as a keyboard)
  - the user leaves the pairing screen
  - 3 minutes pass
  - the app closes
- **If the app is killed mid-pairing**, the next launch sees the saved name and restores it first.

## 3. Main flow: the phone finds the laptop

1. The phone shows: "On your laptop, open **Bluetooth settings**". It includes the Windows and Mac paths. While that page is open, the laptop can be seen by nearby devices.
2. The phone scans continuously while this screen is open and lists **only computers** (Bluetooth device class = computer), using their real names. Laptops already paired appear too and connect directly when tapped.
3. Tapping a laptop that isn't paired yet starts pairing from the phone:
   - Android shows its own "Pair with REIN? Code 123456" dialog.
   - Windows shows the same code and asks the user to confirm.
   - The phone shows "Check your laptop and click **Yes / Pair**".
4. When pairing completes, the phone connects to the laptop as a keyboard, restores its name, and opens the clicker.

**Permissions:**
- Android 12 and newer: Nearby devices (`BLUETOOTH_SCAN` marked as not used for location, `BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE`).
- Android 9–11: location permission, because scanning requires it there.

## 4. Fallback: the laptop finds the phone

- A link under the list: "Can't see your laptop? **Pair from the laptop instead**".
- Steps:
  1. Laptop: Add device → Bluetooth.
  2. Phone: tap **Make visible**.
  3. Laptop: click **`PPTier · <Name>`**.
  4. Confirm the code.
- The rename rules in section 2 apply here too.

## 5. "Your laptops" list

- Shows bonded devices that are computers, **or** that have connected to PPTier before (their addresses are remembered on first connection).
- Headphones, cars and watches never appear. If nothing qualifies, the section is hidden and the main flow shows instead.
- **On launch:** if a laptop has connected before, PPTier reconnects to it by itself and shows "Connecting to REIN…".

## Out of scope / ruled out

- **Windows Swift Pair** ("New device found → Connect" pop-up): for a phone acting as a classic keyboard it needs the phone's own Bluetooth address, which Android hides from apps.
- **Bluetooth Low Energy keyboard (HID over GATT):** not attempted. Support for apps hosting it varies by phone. Classic Bluetooth keyboard mode is the one Android offers officially.
