# Wi-Fi, hotspot and USB link (spec)

Until 1.0.1 PuppeTier for Windows could only be reached over Bluetooth. A laptop with no Bluetooth, or with an
adapter that can't host PuppeTier, had no way to connect. This adds a second way that works over **any** IP network
the phone and laptop share:

- the same Wi-Fi (or the laptop on a network cable to the same router)
- the phone's own hotspot
- the laptop's hotspot (Windows "Mobile hotspot")
- a USB cable, with "USB tethering" switched on on the phone

## The laptop calls the phone

Windows Firewall blocks incoming connections on public networks and shows a security pop-up to any app that listens.
So the laptop never listens. It announces itself, the phone asks to be called, and **the laptop dials the phone**.
Outgoing connections, and answers to a broadcast within about 3 seconds, are allowed by default.
Checked on 12 December 2026: a Windows 11 laptop on a Public Wi-Fi with no firewall rule, and an Android 17 phone.

Everything on the wire is versioned with `"v":1`. Unknown JSON fields are ignored.

### 1. Announce (laptop → everyone, UDP, every 2 s)
One UDP socket per active IPv4 interface (not loopback, not 169.254.x.x, prefix /30 or shorter), bound to that
interface's address and port 0. Each sends to the interface's directed broadcast address **and** 255.255.255.255, port **41235**:

`{"app":"pptier","v":1,"t":"here","id":"<laptop id>","name":"Orange Guava","color":"#FF8F1F","pc":"REIN"}`

`id` is 16 random hex characters, made once and kept in the laptop's settings. Interfaces are re-read every round, so joining a
hotspot or plugging in a cable is noticed within 2 s.

### 2. "Call me" (phone → laptop, UDP, from the phone's port 41235 to the address and port the announcement came from)
`{"app":"pptier","v":1,"t":"call","id":"<laptop id>","port":41235,"n":"<16 random hex>"}`

Sent when the presenter picks the laptop, then again right after every new announcement from it, until the laptop
has dialled (give up after 10 s). `port` is the TCP port the phone is listening on: 41235, or any free port if that one is taken.
The laptop ignores a call whose `id` isn't its own, whose sender isn't in that interface's subnet, or whose `n` it has already handled
(it remembers the last 64), and runs at most 4 dials at once. It dials the packet's **source address**, never an address from the message, with a 4 s timeout.

### 3. By address (fallback)
If announcements don't get through, the presenter types the phone's address in the laptop app. The laptop dials `address:41235` with `"n":null`.
The phone shows "Orange Guava wants to connect" and needs a tap before it goes on, unless it's already waiting for that very laptop.

### 4. Handshake (TCP)
Every message is a frame: `u32 big-endian length` + body. At most 8 KiB until the handshake is over, then 4 MiB. 10 s limit for the whole handshake
(not counting the presenter's tap in section 3, which happens after message 1 and before message 2; the laptop waits up to 60 s for message 2 when `n` is null).

1. laptop → phone, JSON: `{"app":"pptier","v":1,"t":"lan1","id","name","color","pc","n","commit":base64(SHA-256(pubL))}`
2. phone → laptop, JSON: `{"t":"lan2","v":1,"pub":base64(pubP)}`
3. laptop → phone, JSON: `{"t":"lan3","pub":base64(pubL)}`. The phone checks it against `commit` and hangs up if it differs.

`pubL`, `pubP` are fresh P-256 keys in X.509 SubjectPublicKeyInfo DER. The commitment stops someone in the middle from searching for a key that gives the same code.

- `T = SHA-256( utf8("puppetier-lan-1") || SHA-256(body1) || SHA-256(body2) || SHA-256(body3) )`, over the exact bytes sent
- `Z` = raw ECDH shared secret (the 32-byte X coordinate)
- `K(info, n) = HKDF-SHA256(ikm = Z, salt = T, info = utf8(info), length = n)`
- phone → laptop key `K("phone>laptop", 32)`, laptop → phone key `K("laptop>phone", 32)`
- code = first 4 bytes of `K("code", 4)` as an unsigned big-endian number, mod 10000, shown as 4 digits ("0417")

From here every frame body is `AES-256-GCM(key, nonce, plaintext)` = ciphertext followed by the 16-byte tag, no associated data.
`nonce` = 4 zero bytes + u64 big-endian counter, which starts at 0 and goes up by one per frame, separately in each direction. A frame that doesn't decrypt closes the connection.

Plaintext = `[kind u8]` + payload. Kind 1 = JSON, kind 2 = picture, with the same payloads as Bluetooth (docs/specs/windows-app.md). Messages aren't split.

### 5. Trust
- The phone's first encrypted message is the usual `hello`, but with a disguised `id`: the first 32 hex characters of `SHA-256(utf8("puppetier-phone|" + installId + "|" + laptopId))`. The laptop hasn't proved anything yet, and the real id is what lets a phone in over Bluetooth. The laptop recognises both as one phone.
- Being allowed over Wi-Fi doesn't count over Bluetooth, and the other way round: each asks once.
- If the phone holds a key for this laptop id it adds `"proof":base64(HMAC-SHA256(linkKey, utf8("phone") || T))`.
- **Proof valid, phone allowed, not blocked:** `auth ok` with `"proof":base64(HMAC-SHA256(linkKey, utf8("laptop") || T))`.
- **Blocked phone:** `auth denied`.
- **Anything else** (first time over Wi-Fi, forgotten, wrong proof): `auth pending`. The laptop asks Allow/Block and shows the code. The phone shows the same code.
  This is asked once for Wi-Fi even if the phone was already allowed over Bluetooth, because the phone's id alone proves nothing on a shared network.
- **Allow:** the laptop makes a new random 32-byte `linkKey`, saves it with the phone's record, and sends `auth ok` with `"key":base64(linkKey)`. The phone stores it per laptop id.
- The phone only accepts `ok` if the `proof` checks out, or if this connection was `pending` first and `key` is there. Otherwise it hangs up.
- `auth` also carries `"other"`: whether the laptop allows this phone over the other way too (Wi-Fi in a Bluetooth `auth`, Bluetooth in a Wi-Fi `auth ok`). `false` means the phone mustn't use that way by itself.
- **Forget** deletes the link key. **Block** does too.

### 6. Staying connected
- The laptop sends `{"t":"ping"}` every 3 s to **every** phone that has said hello, allowed or still waiting (Bluetooth too).
- The phone sends `{"t":"ping"}` every 5 s on this link. The laptop drops a phone it hasn't heard for 20 s.
- The same phone saying hello on another link replaces its older link.
- If the link drops while presenting, the phone tries again by itself, over whichever way it can reach the laptop. It only switches to the other way if that way is already allowed, so no question appears mid-talk.

## Bluetooth framing fix
The piece number is one byte. It used to wrap from 255 to 0, and 0 also means "new message", so anything over 256 pieces (about 45 KB, less with a small MTU) was lost.
Now it wraps **from 255 to 1**; 0 is only ever the first piece. The laptop also writes JSON as plain UTF-8 instead of `\uXXXX`, which made Hindi, Bengali, Chinese… notes several times larger.

## Words both apps use
| Thing | Wording |
|---|---|
| The second way to connect | **Wi-Fi, hotspot or USB cable** |
| Short label on a phone or laptop row | **Bluetooth** / **Wi-Fi** |
| Phones without the laptop app | **Laptop without PuppeTier?** → Bluetooth keyboard |
| The code | "Check that both screens show **0417**" |
| Manual address, on the laptop | **Phone not showing up? Connect by address** |
