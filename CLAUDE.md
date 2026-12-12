# CLAUDE.md: NR Toggle (Jio 5G NR-only tile)

Context for Claude Code and any other agent working on NR Toggle, the owner's (Aakash's) Android app in the repo `aakashasiapacific/Jio-5g-NR-Only-Toggle-Tile-`. Read the quick rules first; the full register follows. Last updated 12 Dec 2026 (repo build 1, 29 Nov 2026).

**Authority:** his newest message in the current chat, then this file, then the repo README.

## Quick rules

**The vision.** In his words (29 Sep 2026): "I need a app which can enable me to switch to nr only with jio 5g through control panel toggle. When it on its in nr only mode and when i toggle off it goes back to default." A Quick Settings tile: on = NR only (5G SA) on the Jio SIM; off = 5G/4G/3G/2G auto. Auto-detect the Jio SIM. It must be its own app in its own repo.

**The real problem it must solve.** He has no Wi-Fi and no hotspot from anyone ("i live alone so i am forced to use my jio network which keeps dropping the 5g"). Today he opens the hidden phone-info menu through NetMonster and picks NR only by hand. He wants the app to work with no Wi-Fi, "silent seamless", "automatic in background". The current Shizuku build needs Wi-Fi to start Shizuku after every restart, so it does not meet his need yet.

**Working with him.**
- "Dont build first discuss." Discuss the approach and show mockups before writing app code.
- Build APKs on GitHub Actions and send him the APK file directly. He asks "give me the apk" and expects the file, not a link to Actions artifacts.
- Never claim it works on his phone; nothing has been confirmed on his phone yet.
- Short answers. He writes terse, sometimes voice-typed Hinglish; reply in English.

**Design (not built yet).** Last direction he saw: a minimal single-ring screen on pure black. He rejected the Jio-red theme (Jio is blue, about #005AAC), then dropped the Jio theme altogether, and called the NetMonster-style design "cheap and overly complicated n complex". Keep it minimal. His general taste across his apps (inferred from his other projects): AMOLED true black, Apple or One UI style, no clutter.

**Never.**
- Never put this app inside another repo (it was wrongly built as a module in Claude-Meter first).
- Never guess brand colours from memory; check them.
- Never ship a busy dashboard (cards, graphs, tabs) without his yes.

**Build and test.** No local Android SDK in cloud sessions (mirror downloads fail). Every push builds on GitHub Actions (`.github/workflows/build.yml`, Gradle 8.13, JDK 17); the APK goes to the `apk` branch as `NrToggle-<run>.apk`, and pushes to `main` also make a Release. Build number = run number. His phone (inferred from his other projects): Samsung Galaxy S21 FE, One UI, Jio 5G SA.

**Where things stand (12 Dec).** Build 1 (29 Nov) adds wider lookup of the hidden network-mode call after his phone showed "This phone has no setAllowedNetworkTypesForReason". He has not reported back. The no-Wi-Fi method, the redesign and the signing-key question are all open. He deferred the redesign: "we will see this when opus 6 comes out".

---

# Full register

## How to use this file

Single source of context for anyone working on NR Toggle. Tags: **[Stated]** his own words (spelling kept); **[Decided]** recorded in the repo or agreed in chat; **[Inferred]** a conclusion drawn here, to check with him.

**Sources read (12 Dec 2026):** every message, his and Claude's, in the Claude Code session "NR toggle app" (29 Sep to 29 Nov 2026, including its compaction summary of 8 Nov), and the short session "Done" (6 Oct); the repo's README, workflow, Gradle files, manifest and source, and its 2 commits. Tool calls and tool output in the sessions were not read; the mockup images he saw were not available.

## History

- 29 Sep: first built as a `nrtoggle` module inside the Claude-Meter repo (commit 8a2261b, draft PR #1, CI build 32, then build 35 sent as an APK).
- 30 Sep: [Stated] "I said you to build this as another repo not the same in claude meter move it from claude meter repo to different repo." Claude reverted it out of Claude-Meter (commit a9afa8d), closed PR #1. A leftover `apk` branch in Claude-Meter could not be deleted by Claude; he can delete it.
- 30 Sep to 6 Oct: Claude could not create a repo or push to one it had no GitHub app access to. He created the repo ("Okay created the repo", 6 Oct) and said "Okay public the repi"; the push still failed for lack of app access.
- 1 Oct: he tested build 35 and found the Wi-Fi dependency (see Vision).
- 7 to 8 Nov: redesign discussion (see Design). Ended with "Fuck it we will see this when opus 6 comes out" and "Ok end this chat".
- 29 Nov: he reported an error ("Errorv?"). Claude pushed the app to this repo (build 1) with the fix and sent the APK.

## Vision and constraints in his words

- [Stated] 29 Sep: the original request (quoted in Quick rules). Answers to Claude's questions: separate app; off = always 5G/4G/3G/2G auto; auto-detect Jio.
- [Stated] 29 Sep: "If i never switch off my device and net data is off or on the toggle works ???? Like im get frustrated with running shizuku everytime i kill the app"
- [Stated] 1 Oct: "this app needs wifi connection to execute. But brother whole point is i dont have wifi or hotspot of anyone i live alone so i am forced to use my jio network which keeps dropping the 5g so i use netmonster app to open the hidden network setting to execute nr only mode by selecting nr only. Think hard and find a way out to make it not depend on wifi but do it by the secret network settings which opens by dialing certain codes. Make it automatic in background"
- [Stated] 1 Oct, on whether a screen flash is acceptable: "no it be should silent seamless there must be a way out"

## How it works now (build 1)

- [Decided] Changing network mode needs `MODIFY_PHONE_STATE` (system apps only). The app calls the phone service's internal `ITelephony` through Shizuku (ADB rights, no root), using HiddenApiBypass.
- Calls tried in order: `setAllowedNetworkTypesForReason(subId, reason USER, bitmask)`, then `setAllowedNetworkTypes`, then `setPreferredNetworkType(subId, 23 NR only / 26 NR+LTE+GSM+WCDMA)`. Versions with extra trailing parameters are accepted. If none works, the error lists the calls the phone has.
- Bitmasks: NR = 1 shl 19; LTE = bits 12 and 18; WCDMA = bits 2, 7, 8, 9, 14; GSM = bits 15, 0, 1.
- Jio SIM detection: MCC 405 with MNC 840 or 854 to 874, or "jio" in the carrier or display name. Either slot.
- Tile: `TileService`, toggleable; long-press opens the app (`QS_TILE_PREFERENCES`). Setup screen: checklist (Shizuku access, phone permission, add tile), a switch mirroring the tile, "Good to know" notes.
- Current UI is plain Material 3 with dynamic colours and a light base theme (not his preferred style; redesign deferred).
- Package `com.aakash.nrtoggle`, minSdk 29, targetSdk 36, versionCode = run + 100, versionName 1.0.<run>, minify off (reflection).

## The no-Wi-Fi problem: options discussed (none chosen)

| Option | Needs Wi-Fi? | Silent? | Status |
|---|---|---|---|
| Shizuku (current) | Yes, about 10 s after every restart (any Wi-Fi, even with no internet) | Yes | Built |
| Accessibility "freeze-frame": screenshot overlay while the app drives the hidden phone-info menu (`*#*#4636#*#*`) | No | Screen pauses about 1 s; cannot run while locked | Proposed by Claude, not built |
| Shevery (community Shizuku fork) built into the app | Yes, same as Shizuku; its TCP 5555 mode only restarts the helper without Wi-Fi until the next reboot | Yes | He asked twice ("what about building shevery in our app", "Have you built shevery in our app ??"); not built |
| Root | No | Yes | Not wanted (wipes phone, needs a PC) |
| Own-hotspot test (turn on his own hotspot, then try Wireless debugging) | Maybe not | - | Claude asked him to try; no answer yet |

[Inferred] Claude's recommendation: if the hotspot test works, embed the helper (Shevery-style) so setup lives inside the app; if not, build the freeze-frame method.

## Design history

| Step | What he saw | His verdict |
|---|---|---|
| 1 | "Minimal and bold": big glowing green circle, three info boxes, switch history | Wanted it to reflect Jio |
| 2 | Jio red | [Stated] "No way jio color pallete is red or something 🤔 😳" |
| 3 | Jio blue (#005AAC) on navy | [Stated] "Not really. Anyways leave this jio inspired theme. Let's amoled black theme with..." |
| 4 | AMOLED black, four accents (neon green, ice blue, amber, mono white) with and without boxes | Answered by sending NetMonster screenshots: "Netmonster inspired" |
| 5 | NetMonster style: carrier header, RSRP/RSRQ/SNR graph cards, Live table, Log tab, floating tab bar | [Stated] "Looks cheap and overly complicated n complex" |
| 6 | Minimal single ring on pure black, one status line, a small dot | No verdict; deferred |

Scope he gave for the redesign: "All every thing" and "new features and ui". Features floated by Claude (not approved): live network type and signal, switch history, "Keep NR only" auto re-apply, cell details (needs Location permission).

## Bugs and fixes

| Date | Bug | Status |
|---|---|---|
| 1 Oct | App useless without Wi-Fi (Shizuku cannot start) | Open (design problem) |
| 29 Nov | "This phone has no setAllowedNetworkTypesForReason" (reading the mode worked, setting it failed) | Fix in build 1: wider lookup, extra-parameter versions, older call names, error lists available calls. Not confirmed on his phone |
| 30 Sep | Artifact download from GitHub blob storage blocked (403) in cloud sessions | Worked around: CI pushes the APK to the `apk` branch |

## Open items waiting for him

1. Does build 1 switch the mode on his phone? If not, the screenshot of the red error (it lists the calls his phone has).
2. The hotspot test result. This decides Shevery-style embedding versus freeze-frame.
3. Phone brand, model and Android version were never given in this chat ([Inferred] Galaxy S21 FE, One UI, from his other projects; confirm).
4. Which redesign to build (last seen: single ring).
5. Signing key: `app/release.jks` and its password sit in `app/build.gradle.kts` in a public repo. Claude asked on 6 Oct whether to move the key to a repo secret; he never answered, and the code was pushed with the key on 29 Nov. Anyone could sign an update that installs over his. Ask before changing it, because a new key forces an uninstall.
6. Build 1 is signed with a different key from build 35, so the old app must be uninstalled first.

## Never do again

- Building the app inside another project's repo.
- Guessing a brand palette from memory (Jio red).
- Busy multi-card designs.
- Starting to build before he has agreed the approach ("Dont build first discuss").
- Sending CI artifact links instead of the APK file.
