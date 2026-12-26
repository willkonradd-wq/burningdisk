# Locked emulator cores

These are the exact libretro cores (arm64-v8a, 16 KB aligned) that were tested in the
Build A preview (#68) on 2026-12-26. They came from the libretro buildbot
(`nightly/android/latest/arm64-v8a`). CI (see `.github/workflows/build.yml`) unzips these and checks them against
`SHA256SUMS`, so every build, including the Google Play one, ships the same tested
files instead of whatever nightly happens to be current.

To update a core: download the new one, test it on a phone, replace its zip here and
update `SHA256SUMS`.

| Core | Licence | Source |
|---|---|---|
| bsnes | GPL-3.0 | https://github.com/libretro/bsnes-libretro |
| mGBA | MPL-2.0 | https://github.com/libretro/mgba |
| Gambatte | GPL-2.0 | https://github.com/libretro/gambatte-libretro |
| FCEUmm | GPL-2.0 | https://github.com/libretro/libretro-fceumm |
| DeSmuME | GPL-2.0 | https://github.com/libretro/desmume |
