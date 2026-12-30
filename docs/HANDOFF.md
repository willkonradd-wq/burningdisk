# BurningDisk: handoff notes (2026-12-30)

Read this first in a new chat. It sums up where everything stands.

## The project
- Android emulator app on libretro cores (LibretroDroid 0.14.0), Kotlin + Compose.
- Repo: github.com/willkonradd-wq/burningdisk (public). Default branch `main`.
- Two editions:
  - **full** (friends edition, `com.burningdisk.app`)
  - **store** (Google Play edition, `com.burningdisk.player`): paid at $2.99, developer name NoctOwl, closed test "Alpha".
- CI: `.github/workflows/build.yml`.
  - PR builds publish public `preview-prN-RUN` releases, friends APK only.
  - Main builds publish `build-N`, plus a **private draft** "Google Play edition #N (private)" holding the store AAB, APK and R8 mapping.
- Owner is in Vancouver (America/Vancouver). Email for the app: burningdiskemulation@gmail.com.

## Shipped
- **Build A**, merged to main as PR #11, build #74. Uploaded to the Play Alpha track and sent for review on 2026-12-26. It includes:
  - Library sort/filter panel styled like Settings
  - 3D cartridges with real edges, spin gesture, dots that track the swipe
  - 6 new backgrounds
  - per-console vibration, game rumble, rumble on friends' phones
  - friends' controller layout editor
  - DS fixes: interpreter CPU mode; each DS game runs in its own `:ds` process (`DsGameActivity`)
  - resume states tied to the core that made them
  - security hardening: local-network only, Origin check, connection and join caps, layout sanitising
  - Settings → About with open-source licences
  - 16 KB-aligned cores locked in `locked-cores/` (with SHA256SUMS)
  - R8 code shrinking
  - auto-restart of slow TV streams

## In progress
- **Build B**, branch `build-b`, PR #12. Friends edition only; not for Play until the owner says so. Preview: `preview-pr12-75`. It includes:
  - "Add more games" page: centred, Import on top, Patch/Browse underneath
  - selected cartridge follows the phone's tilt (Settings → Home background → "Tilt cartridges with your phone")
  - the owner hasn't reported back on these yet

## Open decisions and to-dos
1. **N64 rumble probably doesn't work**: the core's default `mupen64plus-pak1..4` is a memory pak. Options are a rumble pak on all four ports, or on players 2–4 with P1 keeping the memory pak. Waiting on the owner.
2. Done on `build-b`, not yet tried on a phone: settings and touch layouts changed inside a DS game (own process) are picked up on return, and no longer overwritten by the home process's old copy.
3. Readable native crash reports (debug symbols) for our own code: optional.
4. Game Boy link play over Wi-Fi (Gambatte network link): researched, not built.
5. Play Console: trader status declaration due February 2027. Need 12 opted-in testers for 14 days before production (currently 3).

## Promotion
- Tester page: https://willkonradd-wq.github.io/burningdisk/test/
- Google Group: burningdisk-testers@googlegroups.com
- Play: https://play.google.com/store/apps/details?id=com.burningdisk.player
- An hourly scheduled task auto-replies to tester emails with promo codes, max 5 a day. **Never publish promo codes.**
- Games cleared for ads, with no licence needed:
  - GB Stadium (GBC, CC0)
  - Gruniozerca (NES, public domain)
  - the owner's GEARFALL (GBA)
  - **Sky Hop Party** (N64, ours; see below)
- Tobu Tobu Girl (CC BY 4.0): permission email drafted to wearetangram@gmail.com, **not sent yet**.
- Super Tilt Bro.: dev (@RogerBidon) only takes Twitter/Discord DMs; message drafted.

## Sky Hop Party: our original N64 showcase game
Folder: `showcase/skyhop-n64/`. It has the source, `SkyHopParty.z64` and a README.

How it's built:
- libdragon **trunk** branch. The preview branch's EMUX opcode breaks mupen64plus.
- Its own tiny boot loader (`ipl3_mini.S`) plus a stub, because mupen64plus can't run libdragon's IPL3.
- Draws with raw RDP commands sent via the DPC registers (no RSP).
- Audio goes straight to the AI with physical addresses. libdragon's audio driver crashes mupen64plus-next.

Tested in the app's core (mupen64plus-next) with both GLideN64 and Angrylion: about 60 fps, sound OK.

`showcase/tools/libretro_harness.c` is a headless libretro frontend for testing ROMs:
- input scripts
- PPM frame dumps
- audio capture
- GL via EGL under xvfb

## Rules that stay in force
- Never commit the upload keystore or its passwords.
- Store edition: no Snes9x or other non-commercial code, and no trademarked names or art.
- Ads and listings: no commercial games or ROM hacks.
- Friends-edition changes stay off Play until the owner approves.
