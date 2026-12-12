# Link test kit

A pretend phone and a pretend laptop for the **Wi-Fi, hotspot or USB cable** link. With them you can test one real app without the other one.
They follow [docs/specs/wifi-link.md](../../docs/specs/wifi-link.md) and share no code with the apps, so they also check that the spec is right.

You need Node 18 or newer. There is nothing to install.

```
node selftest.js                 # pretend phone against pretend laptop. Ends with "All passed"
node selftest.js --verbose       # the same, showing every message
```

## Test the real laptop app (pretend phone)

Start PuppeTier on the laptop, then on the same computer or another one on the same network:

```
node fake-phone.js --list 6                     # who is announcing? Shows 6 seconds of it
node fake-phone.js --state phone.json           # connect; click Allow on the laptop, check the code matches
node fake-phone.js --state phone.json --do "wait:view,start,next,next,thumb:1,goto:3,blank,blank,stop"
```

`--state` is the pretend phone's memory. Keep the file and the second run connects without a question. Delete it to be a new phone.
It ends with `DONE` (exit code 0) or `FAILED: why` (exit code 1).

**Script steps for `--do`** (slides count from 1):

| Step | What it does |
|---|---|
| `start` `startHere` `next` `back` `blank` `reset` `stop` `timer` | Presses that button and shows how long the answer took |
| `goto:3` · `source:keys` · `source:slides` | Jumps to slide 3 · picks what the buttons drive |
| `thumb:1` · `thumbs` | Asks for one slide picture · for all of them. `--save folder` keeps them |
| `wait:view` · `wait:2` · `wait:close` | Waits for slide information · 2 seconds · until the link closes |
| `expect:slide=3` · `expect:ready=true` · `expect:slides=6` | Fails unless that becomes true within 3 seconds |

**More options**

| Option | What it does |
|---|---|
| `--call "Orange Guava"` | Which laptop: its name, its computer name or its id. Without it, the first one heard |
| `--wait-dial` | Waits for the laptop's **Connect by address**. `--tap 2` waits 2 s before saying yes |
| `--reconnect` | Connects again and carries on if the link breaks |
| `--lenient` | Carries on when the laptop answers with an error |
| `--patience 30` · `--find 15` | Seconds to wait for Allow · for a laptop to appear |
| `--bad-proof` | Pretends to be a known phone. The laptop must ask, not let it in |
| `--garbage` `--huge-frame` `--replay-frame` | Sends something broken after connecting. The laptop must hang up (that's the pass) |
| `--silent` | Never pings. The laptop must drop it after 20 s: use `--silent --do wait:close` |
| `--name` `--port` `--verbose` | Phone name · port to listen on · also show pings |

## Test the real phone app (pretend laptop)

```
node fake-laptop.js --name "Orange Guava" --allow-after 3
```

It appears on the phone with a 6-slide deck open in "PowerPoint". Slide 3 has two animations, slides 4 and 5 have Bengali and Hindi notes, and every slide has its own picture.
Each button pressed on the phone is printed with the time. Nothing on the computer is controlled.

| Option | What it does |
|---|---|
| `--allow-after 3` · `--block` · `--never-allow` | Clicks Allow after 3 s · clicks Block · never answers |
| `--state laptop.json` | Remembers the phone, so the next start connects without a question |
| `--keys` | No deck: a browser is in front, and Start isn't possible |
| `--note "text"` | Adds the extra hint line |
| `--drop-after 20` | Breaks every link after 20 s, to see the phone reconnect (use `--state`) |
| `--no-ping` | Goes quiet while staying connected. The phone must notice |
| `--loopback` | Announces to this computer only: for an Android emulator whose port 41235 is forwarded here |
| `--dial 192.168.0.102` | Connects to the phone by address. `--no-announce` hides the laptop |
| `--wrong-commit` `--bad-proof` `--no-proof` `--tamper-frame` `--huge-frame` | An impostor or broken laptop. The phone must hang up |
| `--color` `--pc` `--phone-port` `--seconds` `--verbose` | Colour · computer name · port to announce to · stop by itself · also show pings |

## vectors.json

Fixed test keys with every value worked out from them, for checking another implementation step by step. `selftest.js` writes the same file every time.

## Good to know

- Windows may ask about the firewall the first time `fake-phone.js` listens, if Node has no rule yet. The real laptop app never listens, so it never asks.
- Only one program at a time can be the phone on port 41235. Use `--port` on the phone and `--phone-port` on the laptop to keep two tests apart.
