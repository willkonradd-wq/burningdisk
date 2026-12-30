# Minimal boot loader for HLE-booting emulators (runs from RSP DMEM at 0xA4000040).
# Copies 1 MiB of the program image (vectors at 0x80000000, code at 0x80000400)
# from ROM 0x10001000 to RDRAM 0 with PI DMA,
# stores the classic boot info in low RDRAM, and jumps to the program.
# (The normal skyhop.z64 uses libdragon's signed IPL3 for real hardware.)
	.set noreorder
	.set noat
	.text
	.global ipl3
ipl3:
	lui   $t0, 0xA460           # PI registers
1:	lw    $t1, 0x10($t0)
	andi  $t1, $t1, 3
	bnez  $t1, 1b
	nop
	sw    $zero, 0x00($t0)      # PI_DRAM_ADDR = 0 (image starts with the exception vectors)
	li    $t2, 0x10001000
	sw    $t2, 0x04($t0)        # PI_CART_ADDR
	li    $t2, 0x000FFFFF
	sw    $t2, 0x0C($t0)        # PI_WR_LEN: cart -> RDRAM, 1 MiB
2:	lw    $t1, 0x10($t0)
	andi  $t1, $t1, 3
	bnez  $t1, 2b
	nop
	lui   $t3, 0xA000
	sw    $s4, 0x0300($t3)      # TV type (from the PIF boot)
	sw    $s5, 0x030C($t3)      # reset type
	li    $t2, 0x00400000
	sw    $t2, 0x0318($t3)      # memory size: 4 MiB
	li    $t3, 0x80000400
	jr    $t3
	nop
