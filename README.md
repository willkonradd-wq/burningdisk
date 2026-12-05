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
- **Patcher:** applies IPS, UPS and BPS patches to your own base ROMs. BPS and UPS patches are matched to the right base automatically by checksum, and SNES copier headers are handled.
- **Base ROM vault:** keeps clean copies of games you own and labels common hack bases.
- **Player:** touch controls for each system, Bluetooth controller support, save states, autosaved in-game saves, and fast-forward.

## Installing

Every push to `main` builds an APK and publishes it on the [Releases](../../releases) page. Open the latest release on your phone, download the `.apk` and install it. Updates install over the top without losing your games, because all builds use the same signing key.

## Not included

BurningDisk never includes or downloads ROMs, BIOS files or patches. Use your own legally dumped games.

## Planned

- xdelta patches (used by many DS hacks)
- PSP (PPSSPP) and launching a separate PS2 emulator
- Box art and custom themes

## License

GPL-3.0. Some bundled cores have their own terms (Snes9x is non-commercial), so this app must stay free.
