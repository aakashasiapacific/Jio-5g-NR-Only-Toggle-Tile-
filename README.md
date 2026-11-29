# NR Toggle

A Quick Settings tile that puts your Jio SIM into **NR only (5G SA)** when it's on, and back
to **5G/4G/3G/2G auto** when it's off. The Jio SIM is found automatically in either slot.

## Setup
1. Install [Shizuku](https://shizuku.rikka.app/) and start it (wireless debugging).
2. Open NR Toggle and allow Shizuku access and phone access.
3. Add the "NR only" tile to Quick Settings.

Shizuku keeps running until the phone restarts; after a restart, start it again.

## How it works
Changing the network mode needs a system permission, so the app calls the phone service's
internal `ITelephony` interface through Shizuku, which runs the calls with ADB rights (no
root). Phone makers rename or reshape these internal calls, so the app tries
`setAllowedNetworkTypesForReason`, then `setAllowedNetworkTypes`, then
`setPreferredNetworkType`. If none works, the error lists the calls the phone does have.

## Building
GitHub Actions builds a signed APK on every push and puts it on the `apk` branch; pushes to
`main` also publish a release.
