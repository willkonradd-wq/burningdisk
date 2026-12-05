# BurningDisk

An Android emulator front end for ROM hacks and classic games, with a red, PS4-style home screen and a built-in patcher. Made for personal use and friends.

## What it plays

| System | Emulator core |
| --- | --- |
| Game Boy / Game Boy Color | Gambatte |
| Game Boy Advance | mGBA |
| NES | FCEUmm |
| SNES | Snes9x |
| Nintendo 64 | Mupen64Plus-Next |
| Nintendo DS | DeSmuME |
| PlayStation | PCSX ReARMed |

The cores are prebuilt libretro cores from [LemuroidCores](https://github.com/Swordfish90/LemuroidCores), run through [LibretroDroid](https://github.com/Swordfish90/LibretroDroid).

## Features

- **Home screen:** PS4-style tile row on an animated red wave background, with info cards for the selected game.
- **Discover:** a HackDex-style catalog of well-known Pokémon and Zelda hacks, with tags and whether you already have the base ROM.
- **Patcher:** applies IPS, UPS, BPS and xdelta patches to your own base ROMs. BPS and UPS patches are matched to the right base automatically by checksum, SNES copier headers are handled, and xdelta (used by most DS hacks) streams from disk so big DS games patch without running out of memory.
- **Base ROM vault:** keeps clean copies of games you own and labels common hack bases.
- **Player:** touch controls for each system, Bluetooth controller support, save states, autosaved in-game saves, fast-forward, and a portrait mode with the game on top and controls below.
- **Settings:** menu and game orientation, screen filters (sharp, smooth, LCD, CRT), resume where you left off, fast-forward speed, mute, touch-control opacity, size and vibration.
- **Backgrounds:** six colour themes, waves, embers, gradient or your own picture (with dim and blur), animation speed, and tinting by the selected game.

## Installing

Every push to `main` builds an APK and publishes it on the [Releases](../../releases) page. Open the latest release on your phone, download the `.apk` and install it. Updates install over the top without losing your games, because all builds use the same signing key.

## Not included

BurningDisk never includes or downloads ROMs, BIOS files or patches. Use your own legally dumped games.

## Planned

- xdelta patches using the old DJW compression mode (rare; the default LZMA and uncompressed modes work)
- PSP (PPSSPP) and launching a separate PS2 emulator
- Box art and custom themes

## License

GPL-3.0. Some bundled cores have their own terms (Snes9x is non-commercial), so this app must stay free.
