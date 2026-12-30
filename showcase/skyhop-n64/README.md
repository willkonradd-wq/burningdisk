# Sky Hop Party (Nintendo 64)

An original 1-4 player platformer made for BurningDisk showcase videos.
Everything in it is original: the code, pixel art, music, sound effects and the level.
It is built with libdragon, which is public domain (Unlicense), so there are no
licences, credits or permissions needed to show it, share it or put it in ads.

## Playing
- Title screen: each player presses A to join (up to 4), then Player 1 presses START.
- Left/right (stick or D-pad) to run, A or B to jump.
- Grab gems, stomp slimes, bounce on your friends' heads, and race to the flag.
- Falling in a pit or touching spikes costs 3 gems. First to the flag gets +5, the rest +2.
- Players left behind float back to the group in a bubble.
- Leave the title screen alone for 8 seconds and four bots play a demo. That's handy for filming.

## Files
- `SkyHopParty.z64` is the ROM to use in BurningDisk (and RetroArch / mupen64plus).
  It uses a tiny classic boot loader (`ipl3_mini.S`), so it boots on emulators that
  start games the classic way.
- Drawing uses RDP commands sent straight from the CPU, and audio goes straight
  to the audio chip, so no RSP microcode is needed. It works with both the
  GLideN64 and Angrylion renderers.

## Building
Needs the libdragon toolchain and libdragon's `trunk` branch installed in `$N64_INST`.

    make                                          # builds build/skyhop.elf (and skyhop.z64)
    python3 pack.py build/skyhop.elf SkyHopParty.z64

`skyhop.z64` from `make` uses libdragon's own boot code, which is meant for real
hardware and the ares emulator. That version hasn't been tested.
