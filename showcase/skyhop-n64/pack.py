# Build a classic-layout ROM for HLE-booting emulators: a tiny loader as boot
# code, then the flat program image at 0x1000 (loaded to RDRAM 0).
import struct, subprocess, sys
elf, out = sys.argv[1], sys.argv[2]
subprocess.check_call(['/opt/libdragon/bin/mips64-elf-objcopy', '-O', 'binary', elf, '/tmp/skyhop.bin'])
prog = open('/tmp/skyhop.bin', 'rb').read()
assert len(prog) < 0x100000, 'program must fit the 1 MiB classic boot copy'
ipl = bytearray(open('/home/claude/n64/libdragon/boot/bin/ipl3_compat.z64', 'rb').read()[:0x1000])
struct.pack_into('>I', ipl, 0x08, 0x80000400)        # entrypoint
mini = open('/home/claude/n64/skyhop/ipl3_mini.bin', 'rb').read()
ipl[0x40:0x1000] = mini + bytes(0xFC0 - len(mini))    # our tiny loader replaces the boot code
struct.pack_into('>I', ipl, 0x14, 0)
title = b'SKY HOP PARTY'.ljust(20)
ipl[0x20:0x34] = title
ipl[0x3B:0x3F] = b'NSHE'                                # cart id "SH", region E
rom = bytes(ipl) + prog
size = max(0x200000, (len(rom) + 0xFFFFF) // 0x100000 * 0x100000)
rom = bytearray(rom.ljust(size, b'\x00'))                 # pad with zeros: the loader copies 1 MiB, so BSS must come out zeroed
# 6102-style checksum so strict emulators are happy
def crc(r):
    seed = 0xF8CA4DDC
    t1 = t2 = t3 = t4 = t5 = t6 = seed
    for i in range(0x1000, 0x101000, 4):
        d = struct.unpack_from('>I', r, i)[0]
        if (t6 + d) & 0xffffffff < t6: t4 = (t4 + 1) & 0xffffffff
        t6 = (t6 + d) & 0xffffffff
        t3 ^= d
        rr = ((d << (d & 31)) | (d >> (32 - (d & 31)))) & 0xffffffff if d & 31 else d
        t5 = (t5 + rr) & 0xffffffff
        t2 = t2 ^ rr if t2 > d else t2 ^ (t6 ^ d)
        t1 = (t1 + (t5 ^ d)) & 0xffffffff
    return (t6 ^ t4 ^ t3) & 0xffffffff, (t5 ^ t2 ^ t1) & 0xffffffff
c1, c2 = crc(rom)
struct.pack_into('>II', rom, 0x10, c1, c2)
# ipl3_compat reads the load size from 0x10; keep the CRC there only if it is a sane size
open(out, 'wb').write(rom)
print(out, len(rom), 'bytes, program', len(prog))
