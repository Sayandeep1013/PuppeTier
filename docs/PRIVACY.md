# PuppeTier privacy policy

*Last updated: 12 December 2026*

PuppeTier is two apps: **PuppeTier for Android** (the remote) and **PuppeTier for Windows** (the laptop app). This page explains what they do with your information. In short: **nothing leaves your phone and laptop**, except checking for updates.

## What the apps collect
**Nothing.** There are no accounts, no ads, no analytics and no tracking. Nothing is sold or shared.

## What stays on your devices
- **Device names.** Each app makes up a friendly name like *Jade Peach* or *Orange Guava* and keeps it on that device.
- **Which phones you allowed.** The laptop remembers the phones you clicked **Allow** for, in `%APPDATA%\PuppeTier`. Click **Forget** to remove one.
- **Your slides.** While you present, the laptop sends the current slide number and title, your speaker notes and small slide pictures to your phone, directly over Bluetooth or your own local network (Wi-Fi, hotspot or USB cable). They are never uploaded anywhere. Small picture copies are cached in your Windows temp folder.
- **A log file** on the laptop (`%LOCALAPPDATA%\PuppeTier\pptier.log`) to help fix problems. It stays on your laptop unless you send it to us yourself.

The phone never receives window titles from the laptop, only the app name, e.g. "Chrome".

## What others nearby can see
- **The laptop's name.** So that your phone can find it, the laptop announces its PuppeTier name and its Windows computer name: to Bluetooth devices nearby, and every 2 seconds to the local network it's on. You can switch the network part off in the laptop app under **Ways to connect**.
- **Over the network link** (Wi-Fi, hotspot, USB), everything else is encrypted between your phone and laptop.
- **Over Bluetooth,** the link isn't encrypted. Someone nearby with special equipment could read slide titles and notes, or pretend to be a phone you allowed over Bluetooth. If your notes are confidential, use the Wi-Fi, hotspot or USB way.

## Permissions on Android
- **Nearby devices (Bluetooth)** to find your laptop and talk to it. PuppeTier doesn't use Bluetooth to work out where you are. On Android 17 and newer, this permission also covers finding your laptop on the local network.
- **Location** (Android 8 to 11 only): those versions require it for any Bluetooth search. PuppeTier never reads your location.
- **Wi-Fi and network access** to find your laptop over Wi-Fi, a hotspot or a USB cable.
- **Install unknown apps:** only in the version downloaded from GitHub, and only when you tap **Update**, so it can install the new version. The Google Play version updates through Google Play instead.

## Internet use
Both apps go online for one thing only: checking for a new version.
- The Windows app and the GitHub version of the Android app ask GitHub (`api.github.com`) for the latest release, and download it only when you choose to update.
- The Google Play version asks Google Play.

These requests carry no personal information. GitHub and Google see the request like any web visit (your IP address), under their own privacy policies.

## Children
PuppeTier doesn't collect any information from anyone, including children.

## Changes and contact
If this policy changes, the new version will be published here with a new date. Questions? Open an issue at https://github.com/Sayandeep1013/PuppeTier/issues.
