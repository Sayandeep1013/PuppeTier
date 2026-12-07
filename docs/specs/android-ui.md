# PuppeTier for Android: every control, in every state

What each button does, when it's available, and what the user sees afterwards. Rules for every control:

- Touch targets are at least 48 dp.
- Every icon-only button has a TalkBack label.
- Anything the audience would see (ending the show, jumping to slide 1, leaving the laptop) asks first while a slideshow is live.
- Errors from the laptop come back as a snackbar.

Layout rules:
- Edges are 16 dp, gaps between cards are 12 dp, cards have 20 dp inside, and sections start 24 dp down.
- The content stays inside `WindowInsets.safeDrawing` (status bar, navigation bar, camera cutout).
- Shapes come from `MaterialShapes` (`toShape()`). Buttons use `ButtonDefaults.shapes()`, so they morph when pressed.

## Home (laptops nearby)

| Control | State | What it does |
|---|---|---|
| ⋮ More options | always | Menu: *Use as a Bluetooth keyboard*, *Connect over Wi-Fi (advanced)*, *About and updates*. |
| Allow (card) | Nearby-devices permission missing | Android's permission prompt. The card goes away when it's granted. |
| Turn on Bluetooth (card) | Bluetooth off | Android's "turn on Bluetooth" prompt. Quick-settings changes are also picked up within 1.5 s. |
| Laptop card | found, idle | Connects. The card shows "Connecting…" with a loading shape, and the other cards are disabled until it finishes. |
| Laptop card | another laptop connecting | Disabled (dimmed). |
| Cancel (connecting card) | connecting | Stops connecting and goes back to idle. |
| Cancel (Allow card) | laptop asks for Allow | Stops waiting. The laptop's Allow card is left as is. |
| OK (failed / blocked card) | after a failure or Block | Clears the message. Blocked explains how to un-block (Forget on the laptop). |
| Update / Later (update card) | update found | Update downloads with progress. Later hides the card until the next check (6 h later, or a manual one). |
| Open settings / Not now | GitHub build, installs not allowed yet | Opens Android's "Install unknown apps" page for PuppeTier. Coming back continues the update. |
| Close / Try again | update failed | Hides the card / retries the download. |
| Laptop without PuppeTier? | always (when Bluetooth is usable) | Opens the Bluetooth keyboard screen. |

## Remote (connected to PuppeTier for Windows)

| Control | State | What it does |
|---|---|---|
| NEXT | always | Fires on touch-down: next slide or animation. It bounces, its badge morphs, and you feel a haptic tap. Volume down does the same (can be switched off). |
| BACK | always | The same, backwards. Volume up does the same. |
| NEXT / BACK | reconnecting | Dimmed. A press shows "Reconnecting to the laptop…" in a snackbar, and a banner explains why. |
| Blank (eye) | live | Toggles a black screen on the laptop. The phone background goes black too. TalkBack: "Blank the big screen" / "Show the slides again". |
| Blank | not presenting | Disabled: there's nothing to blank. |
| Talk timer | always | Shows the talk time; it starts when the slideshow starts. |
| ⋮ → Restart the timer | timer running | Resets the timer to 0:00. Disabled before the talk starts. |
| ⋮ → Back to the first slide | deck mode, more than 1 slide | Live: asks first. Otherwise it jumps straight away. |
| ⋮ → End the slideshow | live | Asks first, then ends the show on the laptop. |
| ⋮ → Volume buttons = Next/Back | always | Switch. The menu stays open so you see it change. |
| ⋮ → Switch laptop | always | Live: asks first. Then goes back to Home without reconnecting automatically. |
| ⋮ → Use as a Bluetooth keyboard | always | Live: asks first. |
| ⋮ → About and updates | always | About sheet. Updates can't be installed while live ("It'll wait until your slideshow is over"). |
| Impress / PowerPoint ⇄ Keys | a deck is open and the laptop is in another app; hidden while a deck is presenting | Chooses what NEXT/BACK drive. A connected button group: the selected one is filled. |
| Start slideshow (in the slide card) | deck open, not presenting | Starts on the laptop from slide 1. |
| From slide N | deck open, not presenting, on slide > 1 | Starts from the slide the deck is on. |
| Start slideshow (Get-ready card) | other cases that can start | Starts the show. |
| Start (F5) / End (Esc) | keys mode, live | Presses those keys in the app in front on the laptop. |
| Notes card | notes exist | Tap to hide/show (for a quick glance or privacy). |
| Slide strip tile | always | First tap previews the slide on the phone only. A second tap (or *Show everyone*) shows it on the laptop. |
| Show everyone / Cancel (preview) | previewing | Jumps there on the big screen / closes the preview. System back also closes it. |
| Cancel (connecting screen) | waiting for the laptop's first update | Goes back to Home. |

## Bluetooth keyboard

| Control | State | What it does |
|---|---|---|
| ← Back | always | Back to Home (laptops nearby). System back does the same. |
| Allow / Turn on Bluetooth / Try again | permission missing / Bluetooth off / failed | As on Home. |
| Laptop card | paired laptops | Connects as a keyboard. Disabled while another one is connecting. |
| Connect a new laptop | paired laptops exist | Shows the pairing steps. Cancel goes back. |
| Laptop card (pairing) | found while scanning | Starts Android pairing. The busy card explains to check the code. |
| Look again | scan finished with nothing found | Scans again. |
| Pair from the laptop instead / Back | pairing | Switches between "phone finds laptop" and "laptop finds phone". |
| Make visible | pairing from the laptop | Android's "make visible for 3 minutes" prompt. |
| Want slide pictures and notes? | always | Back to PuppeTier for Windows mode (Home). |
| NEXT / BACK | connected | Arrow keys on the laptop, with the same feel as the remote. |
| Start / From this slide / Blank / Go to slide / End | connected | F5 / Shift+F5 / B / a number then Enter / Esc. *End* asks first. *Go to slide* opens a number dialog. |
| ⋮ → Restart the timer, Volume buttons, Disconnect, Use PuppeTier for Windows | connected | Disconnect asks first. |

## Connect over Wi-Fi (advanced)

| Control | State | What it does |
|---|---|---|
| ← Back | always | Back to Home. |
| Found laptop card | on the same Wi-Fi | Asks for the PIN (first time) or connects. Disabled while connecting. |
| Address + Connect | anything typed | Connects to that address. Disabled when empty or while connecting. |
| PIN dialog: Connect / Cancel | first connection | Checks the PIN. A wrong PIN shows an error under the field. |

## About and updates (sheet)

| Control | State | What it does |
|---|---|---|
| Check for updates | nothing checked yet | Shows *Checking…*, then the result. |
| Check again | up to date | The same. |
| Update card | update found / downloading / installing / failed | The same as on Home. |
| How to set up and test | always | Opens the GitHub page in the browser. |
| Swipe down / tap outside | always | Closes the sheet. |

## Updates per build

- **GitHub APK**:
  - Checks `releases/latest` quietly on launch (at most every 6 h).
  - Downloads `PuppeTier-Android.apk` into the app's cache, checks that it's signed with the same key as the installed app, then installs it through `PackageInstaller`. Android shows its own confirmation.
  - Cancelling in that dialog returns to "Update ready".
- **Play build**:
  - Google Play's flexible in-app update. When the download finishes, "Restart now" applies it.
  - If the copy didn't come from Play, About says to check the Play Store.
  - The Play build has no install permission and no self-update code.
