# Compatibility boot stub.
# Emulators that boot N64 games the classic way (and libdragon's ipl3_compat)
# copy the program to 0x80000400, leave boot info in low RDRAM, and jump here.
# Modern libdragon expects that info in DMEM and a stack at the top of RDRAM,
# so set those up, then continue into libdragon's normal entrypoint.
	.set noreorder
	.section .boot
	.global __compat_boot
__compat_boot:
	lui   $t9, 0x8000
	lw    $t0, 0x0318($t9)        # memory size
	bnez  $t0, 1f
	nop
	lui   $t0, 0x0040            # default 4 MiB
1:	lw    $t1, 0x0300($t9)        # TV type
	lw    $t2, 0x030C($t9)        # reset type
	lui   $v0, 0xA400            # DMEM
	sw    $t0, 0x0000($v0)
	lui   $t3, 0x5EED
	sw    $t3, 0x0004($v0)        # entropy (any value)
	sw    $zero, 0x0008($v0)
	sb    $t1, 0x0009($v0)
	sb    $t2, 0x000A($v0)
	sw    $zero, 0x000C($v0)
	addu  $sp, $t9, $t0            # stack at the top of RDRAM
	addiu $sp, $sp, -16
	j     _start
	nop
