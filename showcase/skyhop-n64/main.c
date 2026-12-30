// SKY HOP PARTY - an original 1-4 player platformer for the Nintendo 64.
// Everything (art, music, sound, level) is made in this file and level.h.
// Drawn by the CPU into the framebuffer (no RSP/RDP microcode), so it runs on
// every N64 emulator, including high-level ones.
#include <libdragon.h>
#include <string.h>
#include <stdlib.h>
#include "level.h"

#define SW 320
#define SH 240
#define TS 16
#define MAXP 4
#define FX 16                 // positions are in 1/16 pixel

static inline uint16_t RGB(int r, int g, int b) {
    return ((r >> 3) << 11) | ((g >> 3) << 6) | ((b >> 3) << 1) | 1;
}

static uint32_t rng = 0x1234567;
static int rnd(int n) { rng = rng * 1103515245u + 12345u; return (int)((rng >> 16) % (uint32_t)n); }

/* ---------------------------------------------------------------- art ---- */
// 16x16 hero, '1' body, '2' body shade, 'w' eye white, 'k' black, 'f' feet, '.' clear
static const char *HERO[4][16] = {
 { // idle
  "................","................",".....111111.....","...1111111111...","..111111111111..",
  "..11ww11ww1111..",".111wk11wk11111.",".111wk11wk11111.",".11111111111111.",".11111kkkk11111.",
  ".21111111111112.","..222111111222..","...2222222222...","....ff....ff....","...fff....fff...","................"},
 { // run 1
  "................",".....111111.....","...1111111111...","..111111111111..","..1111ww11ww11..",
  ".11111wk11wk111.",".11111wk11wk111.",".11111111111111.",".1111111kkk1111.",".21111111111112.",
  "..222111111222..","...2222222222...","...ff.....ff....","..fff......ff...","...........f....","................"},
 { // run 2
  "................",".....111111.....","...1111111111...","..111111111111..","..1111ww11ww11..",
  ".11111wk11wk111.",".11111wk11wk111.",".11111111111111.",".1111111kkk1111.",".21111111111112.",
  "..222111111222..","...2222222222...","....ff.....ff...","....ff......fff.","....f...........","................"},
 { // jump
  ".....111111.....","...1111111111...","..111111111111..","..1111ww11ww11..",".11111wk11wk111.",
  ".11111wk11wk111.",".11111111111111.",".1111111kk11111.",".21111111111112.","..222111111222..",
  "...2222222222...","..ff........ff..",".fff........fff.","................","................","................"},
};
static const char *SLIME[2][12] = {
 {"................","......gggg......","....gggggggg....","...gggggggggg...","..ggwkggggwkgg..","..ggwkggggwkgg..",
  ".gggggggggggggg.",".gggggkkkkggggg.",".gggggggggggggg.","hhhhhhhhhhhhhhhh","hhhhhhhhhhhhhhhh","................"},
 {"................","................",".....gggggg.....","...gggggggggg...","..ggwkggggwkgg..","..ggwkggggwkgg..",
  ".gggggggggggggg.","ggggggkkkkgggggg","gggggggggggggggg","hhhhhhhhhhhhhhhh","hhhhhhhhhhhhhhhh","................"},
};
static const char *GEM[3][10] = {
 {"....yy....","...yyyy...","..yywyyy..",".yywyyyyy.","yyyyyyyyyo","oyyyyyyyoo",".ooyyyyoo.","..ooyyoo..","...oooo...","....oo...."},
 {"....yy....","....yy....","...ywyy...","...yyyy...","...yyyyo..","...oyyoo..","...ooyoo..","....ooo...","....oo....","....oo...."},
 {".....y....",".....y....",".....y....",".....w....",".....y....",".....o....",".....o....",".....o....",".....o....",".....o...."},
};

static uint16_t C_W, C_K, C_F, C_SLIME, C_SLIMED, C_GEMY, C_GEMO, C_GEMW;
static uint16_t HERO_COL[4][2];

/* ------------------------------------------------------------ RDP ---- */
// The CPU writes a list of RDP commands (fills and sprite copies) and hands it
// straight to the RDP through its DPC registers. No RSP microcode is involved,
// so this works on every emulator; the CPU only spends time building the list.
#define ATW 128
#define ATH 128
static uint16_t atlas[ATW * ATH] __attribute__((aligned(64)));
typedef struct { const void *key; int flip, pal, w, h, ax, ay; } Slot;
static Slot slots[64]; static int nslots;
static uint64_t dlist[4096] __attribute__((aligned(16)));
static int dn, dmode = -1; static uint32_t dfill = 0xFFFFFFFF, fbaddr;
#define DPC ((volatile uint32_t *)0xA4100000)

static void dp_submit(void) {
    if (!dn) return;
    data_cache_hit_writeback(dlist, dn * 8);
    for (int g = 0; g < 1000000 && (DPC[3] & 0x600); g++) {}      // previous list accepted
    DPC[3] = 0x1;                                                  // read commands from RDRAM
    uint32_t a = PhysicalAddr(dlist), e = a + dn * 8;
    DPC[0] = a; DPC[1] = e;
    for (int g = 0; g < 4000000 && (DPC[2] != e || (DPC[3] & 0x160)); g++) {}   // wait until done
    dn = 0;
}
static inline void dp(uint64_t c) { if (dn >= 4090) dp_submit(); dlist[dn++] = c; }
static void dp_begin(uint32_t fb_phys) {
    fbaddr = fb_phys; dmode = -1; dfill = 0xFFFFFFFF;
    dp(0x3Full << 56 | 2ull << 51 | (uint64_t)(SW - 1) << 32 | fbaddr);             // color image: 16-bit, 320 wide
    dp(0x2Dull << 56 | (uint64_t)(SW << 2) << 12 | (SH << 2));                       // scissor 0,0 - 320,240
    dp(0x3Dull << 56 | 2ull << 51 | (uint64_t)(ATW - 1) << 32 | PhysicalAddr(atlas)); // texture image: the atlas
}
static void dp_end(void) { dp(0x29ull << 56); dp_submit(); }                       // SYNC_FULL
static void dp_mode(int m) {
    if (dmode == m) return;
    dp(0x27ull << 56);                                                             // SYNC_PIPE
    dp(m == 0 ? (0x2Full << 56 | 3ull << 52) : (0x2Full << 56 | 2ull << 52 | 1));  // fill / copy + alpha test
    dmode = m;
}

static void rect(int x, int y, int w, int h, uint16_t c) {
    if (x < 0) { w += x; x = 0; }
    if (y < 0) { h += y; y = 0; }
    if (x + w > SW) w = SW - x;
    if (y + h > SH) h = SH - y;
    if (w <= 0 || h <= 0) return;
    dp_mode(0);
    uint32_t fc = ((uint32_t)c << 16) | c;
    if (fc != dfill) { dp(0x37ull << 56 | fc); dfill = fc; }
    int x1 = x + w - 1, y1 = y + h - 1;
    dp(0x36ull << 56 | (uint64_t)(x1 << 2) << 44 | (uint64_t)(y1 << 2) << 32 | (uint64_t)(x << 2) << 12 | (uint64_t)(y << 2));
}

// draw a w x h piece of the atlas at (ax, ay) to the screen at (x, y); transparent texels are skipped
static void sprite(int ax, int ay, int w, int h, int x, int y) {
    int s0 = 0, t0 = 0;
    if (x < 0) { s0 = -x; w += x; x = 0; }
    if (y < 0) { t0 = -y; h += y; y = 0; }
    if (x + w > SW) w = SW - x;
    if (y + h > SH) h = SH - y;
    if (w <= 0 || h <= 0) return;
    dp_mode(1);
    dp(0x26ull << 56); dp(0x28ull << 56);                                         // SYNC_LOAD, SYNC_TILE
    dp(0x35ull << 56 | 2ull << 51 | 4ull << 41);                                    // tile 0: RGBA16, 16 px per line
    dp(0x34ull << 56 | (uint64_t)(ax << 2) << 44 | (uint64_t)(ay << 2) << 32 | (uint64_t)((ax + 15) << 2) << 12 | (uint64_t)((ay + 15) << 2));
    int x1 = x + w - 1, y1 = y + h - 1;
    dp(0x24ull << 56 | (uint64_t)(x1 << 2) << 44 | (uint64_t)(y1 << 2) << 32 | (uint64_t)(x << 2) << 12 | (uint64_t)(y << 2));
    dp((uint64_t)((ax + s0) << 5) << 48 | (uint64_t)((ay + t0) << 5) << 32 | (uint64_t)(4 << 10) << 16 | (1 << 10));
}

static uint16_t art_color(char c, int pal) {
    switch (c) {
        case '.': return 0;
        case '1': return HERO_COL[pal][0];
        case '2': return HERO_COL[pal][1];
        case 'w': return C_W;
        case 'k': return C_K;
        case 'f': return C_F;
        case 'g': return C_SLIME;
        case 'h': return C_SLIMED;
        case 'y': return C_GEMY;
        case 'o': return C_GEMO;
        default:  return C_W;
    }
}
// put pixel art into the next free 16x16 atlas cell and remember where
static void atlas_add(const void *key, const char **rows, const uint16_t *px, int h, int w, int flip, int pal) {
    int cell = nslots, ax = (cell % (ATW / 16)) * 16, ay = (cell / (ATW / 16)) * 16;
    for (int j = 0; j < 16; j++) for (int i = 0; i < 16; i++) {
        uint16_t c = 0;
        if (j < h && i < w) c = rows ? art_color(rows[j][flip ? w - 1 - i : i], pal) : px[j * 16 + i];
        atlas[(ay + j) * ATW + ax + i] = c;
    }
    slots[nslots++] = (Slot){key, flip, pal, w, h, ax, ay};
}
static Slot *find_slot(const void *key, int flip, int pal) {
    for (int k = 0; k < nslots; k++) if (slots[k].key == key && slots[k].flip == flip && slots[k].pal == pal) return &slots[k];
    return NULL;
}
static void blit_art(const char **rows, int h, int w, int x, int y, int flip, int pal) {
    Slot *sl = find_slot(rows, flip, pal);
    if (sl) sprite(sl->ax, sl->ay, w, h, x, y);
}

/* 5x7 font, each row is 5 bits (MSB = left) */
static const char FONT_CH[] = " 0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ!:-x/.?";
static const uint8_t FONT[][7] = {
 {0,0,0,0,0,0,0},
 {14,17,19,21,25,17,14},{4,12,4,4,4,4,14},{14,17,1,2,4,8,31},{30,1,1,14,1,1,30},{2,6,10,18,31,2,2},
 {31,16,30,1,1,17,14},{6,8,16,30,17,17,14},{31,1,2,4,8,8,8},{14,17,17,14,17,17,14},{14,17,17,15,1,2,12},
 {14,17,17,31,17,17,17},{30,17,17,30,17,17,30},{14,17,16,16,16,17,14},{30,17,17,17,17,17,30},{31,16,16,30,16,16,31},
 {31,16,16,30,16,16,16},{14,17,16,23,17,17,15},{17,17,17,31,17,17,17},{14,4,4,4,4,4,14},{7,2,2,2,2,18,12},
 {17,18,20,24,20,18,17},{16,16,16,16,16,16,31},{17,27,21,21,17,17,17},{17,25,21,19,17,17,17},{14,17,17,17,17,17,14},
 {30,17,17,30,16,16,16},{14,17,17,17,21,18,13},{30,17,17,30,20,18,17},{15,16,16,14,1,1,30},{31,4,4,4,4,4,4},
 {17,17,17,17,17,17,14},{17,17,17,17,17,10,4},{17,17,17,21,21,21,10},{17,17,10,4,10,17,17},{17,17,10,4,4,4,4},
 {31,1,2,4,8,16,31},{4,4,4,4,4,0,4},{0,12,12,0,12,12,0},{0,0,0,31,0,0,0},{0,17,10,4,10,17,0},{1,2,2,4,8,8,16},
 {0,0,0,0,0,12,12},{14,17,1,6,4,0,4},
};
static void text_pass(const char *s, int x, int y, int sc, uint16_t col) {
    for (; *s; s++, x += 6 * sc) {
        const char *p = strchr(FONT_CH, *s >= 'a' && *s <= 'z' && *s != 'x' ? *s - 32 : *s);
        int idx = p ? (int)(p - FONT_CH) : 0;
        for (int r = 0; r < 7; r++) {
            int bits = FONT[idx][r], c = 0;
            while (c < 5) {
                if (!(bits & (16 >> c))) { c++; continue; }
                int c0 = c; while (c < 5 && (bits & (16 >> c))) c++;
                rect(x + c0 * sc, y + r * sc, (c - c0) * sc, sc, col);
            }
        }
    }
}
static void text(const char *s, int x, int y, int sc, uint16_t col, uint16_t shadow) {
    if (shadow) text_pass(s, x + sc / 2 + 1, y + sc / 2 + 1, sc, shadow);
    text_pass(s, x, y, sc, col);
}
static int text_w(const char *s, int sc) { return (int)strlen(s) * 6 * sc - sc; }
static void text_c(const char *s, int y, int sc, uint16_t col, uint16_t sh) { text(s, (SW - text_w(s, sc)) / 2, y, sc, col, sh); }

/* -------------------------------------------------------------- tiles ---- */
enum { T_EMPTY, T_GROUND, T_BRICK, T_CLOUD, T_SPIKE, T_SPRING, T_FLAG, T_CHECK };
static uint8_t tiles[LVL_H][LVL_W];
static uint8_t gem_here[LVL_H][LVL_W];
static uint16_t tile_px[8][TS * TS];      // pre-drawn tile art
static uint16_t grass_px[TS * TS];        // ground with grass on top

static void make_tiles(void) {
    for (int y = 0; y < TS; y++)
        for (int x = 0; x < TS; x++) {
            int i = y * TS + x;
            // dirt with pebbles
            int peb = ((x * 7 + y * 13) % 23 == 0) || ((x * 11 + y * 5) % 31 == 0);
            uint16_t dirt = peb ? RGB(120, 72, 40) : RGB(158, 98, 52);
            tile_px[T_GROUND][i] = dirt;
            // grass cap
            int edge = 4 + ((x * 5) % 3 == 0);
            grass_px[i] = y < edge - 1 ? RGB(92, 200, 80) : y < edge ? RGB(60, 150, 60) : dirt;
            // brick
            int row = y / 4, off = (row & 1) ? 4 : 0;
            int mortar = (y % 4 == 3) || (((x + off) % 8) == 7);
            tile_px[T_BRICK][i] = mortar ? RGB(110, 50, 36) : (y % 4 == 0 ? RGB(232, 128, 80) : RGB(200, 96, 60));
            // cloud (one-way)
            int cy = y < 6;
            int puff = (x - 4) * (x - 4) + (y - 4) * (y - 4) < 20 || (x - 11) * (x - 11) + (y - 3) * (y - 3) < 22 || (y >= 3 && y <= 7);
            tile_px[T_CLOUD][i] = (cy || y <= 7) && puff ? (y < 2 ? RGB(255, 255, 255) : y > 5 ? RGB(200, 214, 240) : RGB(240, 244, 255)) : 0;
            // spike
            int sx = x % 8, h = sx < 4 ? sx : 7 - sx;
            tile_px[T_SPIKE][i] = (y >= 15 - h * 3 && y > 4) ? (sx == 3 || sx == 4 ? RGB(230, 236, 240) : RGB(150, 160, 175)) : 0;
            if (y >= 14) tile_px[T_SPIKE][i] = RGB(90, 96, 110);
            // spring
            uint16_t sp = 0;
            if (y >= 4 && y <= 6 && x >= 1 && x <= 14) sp = RGB(240, 70, 80);
            if (y >= 7 && y <= 13 && (x == 4 || x == 11 || ((y & 1) && x >= 4 && x <= 11))) sp = RGB(200, 200, 210);
            if (y >= 14 && x >= 2 && x <= 13) sp = RGB(90, 90, 100);
            tile_px[T_SPRING][i] = sp;
        }
}

/* --------------------------------------------------------- background ---- */
static uint16_t sky[SH];
static uint8_t hill_far[512], hill_near[512];
static void make_bg(void) {
    for (int y = 0; y < SH; y++) {
        int t = y * 255 / SH;
        sky[y] = RGB(96 + t * 80 / 255, 170 + t * 50 / 255, 255 - t * 30 / 255);
    }
    for (int x = 0; x < 512; x++) {
        float a = x * 6.2831853f / 512.0f;
        hill_far[x] = (uint8_t)(150 + 18 * __builtin_sinf(a * 2) + 10 * __builtin_sinf(a * 5 + 1)) & ~1;
        hill_near[x] = (uint8_t)(182 + 14 * __builtin_sinf(a * 3 + 2) + 8 * __builtin_sinf(a * 7)) & ~1;
    }
}
static int clouds_x[6] = {20, 110, 200, 300, 380, 460}, clouds_y[6] = {30, 60, 22, 48, 70, 36};
static void draw_bg(int camx) {
    for (int y = 0; y < SH; y += 4) rect(0, y, SW, 4, sky[y]);
    uint16_t cw = RGB(250, 252, 255), cs = RGB(214, 228, 246);
    for (int k = 0; k < 6; k++) {
        int cx = ((clouds_x[k] - camx / 8) % 512 + 512) % 512 - 60;
        rect(cx, clouds_y[k], 46, 10, cw); rect(cx + 8, clouds_y[k] - 6, 24, 8, cw);
    }
    for (int k = 0; k < 6; k++) {
        int cx = ((clouds_x[k] - camx / 8) % 512 + 512) % 512 - 60;
        rect(cx + 4, clouds_y[k] + 9, 38, 3, cs);
    }
    // hills: runs of equal height become one fill each
    int foff = camx / 4, noff = camx / 2;
    uint16_t far = RGB(120, 170, 210), near = RGB(84, 170, 110), nearl = RGB(110, 196, 120);
    for (int x = 0; x < SW;) {
        int h = hill_far[(x + foff) & 511], x0 = x;
        while (x < SW && hill_far[(x + foff) & 511] == h) x++;
        rect(x0, h, x - x0, SH - h, far);
    }
    for (int pass = 0; pass < 2; pass++)
        for (int x = 0; x < SW;) {
            int h = hill_near[(x + noff) & 511], x0 = x;
            while (x < SW && hill_near[(x + noff) & 511] == h) x++;
            if (pass == 0) rect(x0, h, x - x0, 2, nearl); else rect(x0, h + 2, x - x0, SH - h - 2, near);
        }
}

/* --------------------------------------------------------------- audio ---- */
#define AFREQ 22050
typedef struct { int freq, freq_end, len, pos, vol, wave; } Sfx;   // wave 0 square, 1 noise, 2 triangle
static Sfx sfx[6];
static void play(int f0, int f1, int ms, int vol, int wave) {
    for (int i = 0; i < 6; i++) if (sfx[i].pos >= sfx[i].len) {
        sfx[i] = (Sfx){f0, f1, AFREQ * ms / 1000, 0, vol, wave}; return;
    }
}
static void sfx_jump(void)   { play(330, 700, 110, 2600, 0); }
static void sfx_gem(void)    { play(1320, 1320, 60, 2200, 0); play(1760, 1980, 140, 1800, 0); }
static void sfx_stomp(void)  { play(220, 60, 120, 3600, 1); }
static void sfx_spring(void) { play(200, 1200, 260, 2600, 0); }
static void sfx_hurt(void)   { play(400, 90, 300, 3000, 0); }
static void sfx_flag(void)   { play(523, 523, 120, 2400, 0); play(659, 659, 240, 2000, 0); play(784, 1046, 420, 2000, 0); }

// Original tune: melody + bass, in semitones from A (MIDI-ish), 0 = rest. Eighth notes.
static const int8_t MEL[64] = {
  64,0,67,0,71,69,67,64, 62,0,64,67,69,0,67,0, 64,0,67,0,71,72,74,0, 72,71,69,67,69,0,0,0,
  60,0,64,0,67,64,62,60, 62,0,64,62,60,0,57,0, 60,62,64,67,69,67,64,62, 60,0,0,0,64,0,67,0 };
static const int8_t BAS[16] = { 40,40,43,43, 38,38,43,43, 40,40,43,43, 36,36,38,43 };
static int music_on = 1, mpos, mstep, mph1, mph2;
static int midi_hz(int n) { // 440 * 2^((n-69)/12), integer table-free
    static const int base[12] = {8372,8870,9397,9956,10548,11175,11840,12544,13290,14080,14917,15804}; // C9..B9 *1
    int oct = n / 12, idx = n % 12; int hz = base[idx];
    for (int o = oct; o < 10; o++) hz >>= 1;
    return hz;
}
static uint32_t noise = 1;
// Audio goes straight to the AI with physical addresses (some emulators don't mask
// the uncached addresses libdragon's driver uses, which crashes them).
#define AI ((volatile uint32_t *)0xA4500000)
#define ABUF 512                                   // stereo frames per buffer (~23 ms)
static int16_t abuf[3][ABUF * 2] __attribute__((aligned(16)));
static int anext;
static void audio_start(void) {
    int dac = 48681812 / AFREQ;                    // NTSC video clock / sample rate
    int bit = dac / 66; if (bit > 16) bit = 16;
    AI[4] = dac - 1; AI[5] = bit - 1;
}
static void mix(int16_t *buf, int n) {
    for (int i = 0; i < n; i++) {
        int s = 0;
        if (music_on) {
            int step_len = AFREQ / 8;              // 8 eighth-notes per second (120 bpm)
            if (++mpos >= step_len) { mpos = 0; mstep = (mstep + 1) & 63; }
            int m = MEL[mstep], b = BAS[(mstep >> 2) & 15];
            int env = 900 - (mpos * 700 / step_len);
            if (m) { mph1 += midi_hz(m) * 65536 / AFREQ; s += ((mph1 >> 15) & 1) ? env : -env; }
            mph2 += midi_hz(b) * 65536 / AFREQ;
            int tri = (mph2 >> 6) & 1023; tri = tri < 512 ? tri : 1023 - tri;
            s += (tri - 256) * 4;
        }
        for (int k = 0; k < 6; k++) {
            Sfx *f = &sfx[k];
            if (f->pos >= f->len) continue;
            int fr = f->freq + (f->freq_end - f->freq) * f->pos / f->len;
            int v = f->vol * (f->len - f->pos) / f->len;
            int ph = (int)((long long)f->pos * fr * 2 / AFREQ);
            if (f->wave == 1) { noise ^= noise << 13; noise ^= noise >> 17; noise ^= noise << 5; s += (noise & 1) ? v : -v; }
            else s += (ph & 1) ? v : -v;
            f->pos++;
        }
        if (s > 32000) s = 32000;
        if (s < -32000) s = -32000;
        buf[i * 2] = buf[i * 2 + 1] = (int16_t)s;
    }
}
static void audio_fill(void) {
    for (int guard = 0; guard < 3 && !(AI[3] & 0x80000000); guard++) {   // FIFO not full
        int16_t *b = abuf[anext];
        mix(b, ABUF);
        data_cache_hit_writeback(b, sizeof abuf[0]);
        AI[0] = PhysicalAddr(b);
        AI[1] = sizeof abuf[0];
        AI[2] = 1;
        anext = (anext + 1) % 3;
    }
}

/* ------------------------------------------------------------- world ---- */
typedef struct {
    int active, joined, bot;
    int x, y, vx, vy;           // 1/16 px; x,y = top-left of 12x14 box
    int on_ground, coyote, jbuf, face, anim, squash, hurt, bubble;
    int gems, finished, place, rx, ry;    // respawn point (px)
    int stuck, lastx, bot_jump;
} Player;
static Player P[MAXP];
typedef struct { int alive, x, y, vx, anim, dead; } Slime;
static Slime slimes[16]; static int nslimes;
typedef struct { int x0, y0, axis, range, phase, x, y, dx, dy; } Mover;   // moving platform 3 tiles wide
static Mover movers[4]; static int nmovers;
static int flagx, flagy, spawnx, spawny, total_gems, frame, camx, finish_timer, any_finished;
static int checkpoints_x[8], ncheck;
static int rumble_t[MAXP];

static void rumble(int p, int frames) {
    if (P[p].bot) return;
    rumble_t[p] = frames;
    joypad_set_rumble_active(p, true);
}

static int solid_at(int px, int py, int vy_down, int prev_bottom) {
    if (px < 0) return 1;
    if (px >= LVL_W * TS) return 1;
    if (py < 0) return 0;
    if (py >= LVL_H * TS) return 0;
    int t = tiles[py / TS][px / TS];
    if (t == T_GROUND || t == T_BRICK) return 1;
    if (t == T_CLOUD && vy_down && prev_bottom <= (py / TS) * TS) return 1;
    return 0;
}
static int tile_at(int px, int py) {
    if (px < 0 || py < 0 || px >= LVL_W * TS || py >= LVL_H * TS) return T_EMPTY;
    return tiles[py / TS][px / TS];
}

static void load_level(void) {
    nslimes = nmovers = total_gems = ncheck = 0;
    for (int y = 0; y < LVL_H; y++)
        for (int x = 0; x < LVL_W; x++) {
            char c = LEVEL[y][x];
            int t = T_EMPTY;
            gem_here[y][x] = 0;
            switch (c) {
                case '#': t = T_GROUND; break;
                case 'B': t = T_BRICK; break;
                case '=': t = T_CLOUD; break;
                case '^': t = T_SPIKE; break;
                case 'S': t = T_SPRING; break;
                case 'F': flagx = x * TS; flagy = y * TS; break;
                case 'C': checkpoints_x[ncheck++] = x * TS; break;
                case '*': gem_here[y][x] = 1; total_gems++; break;
                case 'E': slimes[nslimes++] = (Slime){1, x * TS, y * TS + 4, -1, 0, 0}; break;
                case 'M': movers[nmovers++] = (Mover){x * TS, y * TS, 0, 72, 0}; break;
                case 'V': movers[nmovers++] = (Mover){x * TS, y * TS, 1, 64, 0}; break;
                case 'P': spawnx = x * TS; spawny = y * TS; break;
            }
            tiles[y][x] = t;
        }
}

static void reset_players(void) {
    for (int i = 0; i < MAXP; i++) {
        Player *p = &P[i];
        int keep_j = p->joined, keep_b = p->bot;
        memset(p, 0, sizeof *p);
        p->joined = keep_j; p->bot = keep_b; p->active = keep_j;
        p->x = (spawnx + i * 18) * FX; p->y = spawny * FX; p->face = 1;
        p->rx = spawnx + i * 18; p->ry = spawny;
    }
    camx = 0; finish_timer = 0; any_finished = 0;
}

/* inputs for one frame */
typedef struct { int left, right, jump, jump_pressed, start_pressed; } Input;

static int k_dist(int a, int b) { return a != b; }
static void bot_input(int i, Input *in) {
    Player *p = &P[i];
    int px = p->x / FX, py = p->y / FX, foot = py + 15;
    in->right = 1;
    // hang back a little so the bots don't all move as one blob
    int lead = 0; for (int k = 0; k < MAXP; k++) if (P[k].active && P[k].x > P[lead].x) lead = k;
    if (k_dist(i, lead) > 0 && P[lead].x / FX - px < 10 + i * 6 && i != lead && (frame + i * 37) % 200 < 60) in->right = 0;
    int front = px + 14;
    int wall = solid_at(front + 3, py + 4, 0, 0) || solid_at(front + 3, py + 12, 0, 0);
    int ledge = p->on_ground && !solid_at(front + 1, foot + 3, 1, foot) && !solid_at(front + 1, foot + 20, 1, foot);
    int spike = tile_at(front + 10, foot + 2) == T_SPIKE;
    int enemy = 0;
    for (int k = 0; k < nslimes; k++)
        if (slimes[k].alive && slimes[k].x > px && slimes[k].x - px < 30 && abs(slimes[k].y - py) < 18) enemy = 1;
    if (px == p->lastx) p->stuck++; else p->stuck = 0;
    p->lastx = px;
    int want = wall || ledge || spike || enemy || p->stuck > 25 || rnd(300) == 0;
    if (p->stuck > 70) { in->right = 0; in->left = (frame / 25) & 1; }
    if (want && (p->on_ground || p->coyote) && !p->bot_jump) { in->jump_pressed = 1; p->bot_jump = 22; }
    if (p->bot_jump) { in->jump = 1; p->bot_jump--; }
}

static void respawn(Player *p) {
    // Someone still running? Float back to them in a bubble, the camera stays put.
    for (int k = 0; k < MAXP; k++) {
        Player *q = &P[k];
        if (q != p && q->active && !q->bubble && !q->finished) {
            p->x = camx * FX; p->y = 40 * FX; p->vx = p->vy = 0; p->bubble = 1; p->hurt = 60;
            return;
        }
    }
    // Nobody left: back to the last checkpoint, and bring the camera with you.
    int best = spawnx;
    for (int k = 0; k < ncheck; k++) if (checkpoints_x[k] <= p->x / FX + 8 && checkpoints_x[k] > best) best = checkpoints_x[k];
    p->x = best * FX; p->y = (spawny - 8) * FX; p->vx = p->vy = 0; p->hurt = 60; p->bubble = 0;
    camx = best - 100; if (camx < 0) camx = 0;
}

static void lose_gems(Player *p, int n) { p->gems = p->gems > n ? p->gems - n : 0; }

static void move_player(int i, Input *in) {
    Player *p = &P[i];
    if (!p->active) return;
    if (p->finished) { p->vx = 0; p->anim = 0; return; }
    if (p->bubble) {   // floating back to the leader after falling behind
        int lead = -1;
        for (int k = 0; k < MAXP; k++) if (P[k].active && !P[k].bubble && (lead < 0 || P[k].x > P[lead].x)) lead = k;
        if (lead >= 0) {
            int tx = P[lead].x - (18 + 14 * i) * FX, ty = P[lead].y - (30 + 6 * i) * FX;
            p->x += (tx - p->x) / 10; p->y += (ty - p->y) / 10;
            if (abs(tx - p->x) < 8 * FX && abs(ty - p->y) < 8 * FX) { p->bubble = 0; p->vx = p->vy = 0; p->hurt = 30; }
        } else {   // nobody to fly to: pop out safely at the last checkpoint
            p->bubble = 0; respawn(p);
        }
        return;
    }
    int accel = p->on_ground ? 5 : 3, maxv = 44;
    if (in->left && !in->right) { p->vx -= accel; p->face = 0; }
    else if (in->right && !in->left) { p->vx += accel; p->face = 1; }
    else { if (p->vx > 0) p->vx = p->vx > 5 ? p->vx - 5 : 0; else p->vx = p->vx < -5 ? p->vx + 5 : 0; }
    if (p->vx > maxv) p->vx = maxv;
    if (p->vx < -maxv) p->vx = -maxv;

    if (in->jump_pressed) p->jbuf = 7;
    if (p->jbuf) p->jbuf--;
    if (p->on_ground) p->coyote = 6; else if (p->coyote) p->coyote--;
    if (p->jbuf && p->coyote) { p->vy = -112; p->coyote = 0; p->jbuf = 0; p->on_ground = 0; sfx_jump(); p->squash = 6; }
    if (!in->jump && p->vy < -38) p->vy = -38;     // short hop when released early
    p->vy += 6;
    if (p->vy > 100) p->vy = 100;

    // X movement
    int nx = p->x + p->vx;
    int px = nx / FX, py = p->y / FX;
    if (p->vx > 0 && (solid_at(px + 13, py + 1, 0, 0) || solid_at(px + 13, py + 13, 0, 0))) { nx = ((px + 13) / TS * TS - 14) * FX; p->vx = 0; }
    if (p->vx < 0 && (solid_at(px + 1, py + 1, 0, 0) || solid_at(px + 1, py + 13, 0, 0))) { nx = ((px + 1) / TS * TS + TS - 1) * FX; p->vx = 0; }
    p->x = nx;

    // Y movement
    int prev_bottom = p->y / FX + 15;
    int ny = p->y + p->vy;
    px = p->x / FX; py = ny / FX;
    p->on_ground = 0;
    if (p->vy >= 0) {
        int fy = py + 15;
        if (solid_at(px + 2, fy, 1, prev_bottom) || solid_at(px + 11, fy, 1, prev_bottom)) {
            ny = (fy / TS * TS - 15) * FX; p->vy = 0; p->on_ground = 1;
            if (!p->squash) p->squash = 0;
        }
    } else if (solid_at(px + 2, py, 0, 0) || solid_at(px + 11, py, 0, 0)) {
        ny = ((py / TS) * TS + TS) * FX; p->vy = 0;
    }
    p->y = ny;

    // moving platforms
    for (int k = 0; k < nmovers; k++) {
        Mover *m = &movers[k];
        int bx = p->x / FX, by = p->y / FX + 15;
        if (p->vy >= 0 && bx + 11 > m->x && bx + 2 < m->x + 48 && by >= m->y && by <= m->y + 8 && prev_bottom <= m->y + 4) {
            p->y = (m->y - 15) * FX; p->vy = 0; p->on_ground = 1;
            p->x += m->dx * FX; p->y += m->dy * FX;
        }
    }

    // springs and spikes under feet
    int ft = tile_at(p->x / FX + 7, p->y / FX + 16);
    int body = tile_at(p->x / FX + 7, p->y / FX + 10);
    if (p->on_ground && ft == T_SPRING) { p->vy = -168; p->on_ground = 0; sfx_spring(); p->squash = 10; }
    if ((ft == T_SPIKE && p->on_ground) || body == T_SPIKE) {
        if (!p->hurt) { sfx_hurt(); lose_gems(p, 3); rumble(i, 20); respawn(p); }
    }
    if (p->y / FX > LVL_H * TS + 20) { sfx_hurt(); lose_gems(p, 3); rumble(i, 20); respawn(p); }

    // gems
    int cx0 = (p->x / FX) / TS, cy0 = (p->y / FX) / TS;
    for (int ty = cy0; ty <= cy0 + 1 && ty < LVL_H; ty++)
        for (int tx = cx0; tx <= cx0 + 1 && tx < LVL_W; tx++)
            if (ty >= 0 && gem_here[ty][tx]) {
                int gx = tx * TS + 3, gy = ty * TS + 3;
                if (p->x / FX + 12 > gx && p->x / FX < gx + 10 && p->y / FX + 14 > gy && p->y / FX < gy + 10) {
                    gem_here[ty][tx] = 0; p->gems++; sfx_gem();
                }
            }

    // flag
    if (!p->finished && p->x / FX + 12 >= flagx + 4 && p->x / FX <= flagx + 12 && p->y / FX + 14 >= flagy - 48) {
        p->finished = 1; p->gems += any_finished ? 2 : 5; p->place = any_finished + 1; any_finished++;
        sfx_flag(); rumble(i, 30);
        if (!finish_timer) finish_timer = 1;
    }

    if (p->hurt) p->hurt--;
    if (p->squash) p->squash--;
    if (p->on_ground && p->vx) p->anim++;
}

static void player_interactions(void) {
    // stomping slimes and bouncing on friends
    for (int i = 0; i < MAXP; i++) {
        Player *p = &P[i];
        if (!p->active || p->bubble || p->finished) continue;
        int px = p->x / FX, py = p->y / FX;
        for (int k = 0; k < nslimes; k++) {
            Slime *s = &slimes[k];
            if (!s->alive) continue;
            if (px + 12 > s->x + 2 && px < s->x + 14 && py + 15 > s->y && py < s->y + 11) {
                if (p->vy > 0 && py + 15 < s->y + 8) {
                    s->alive = 0; s->dead = 20; p->vy = -80; p->gems++; sfx_stomp(); rumble(i, 8);
                } else if (!p->hurt) {
                    sfx_hurt(); lose_gems(p, 1); p->hurt = 60; p->vy = -60; p->vx = (px < s->x) ? -40 : 40; rumble(i, 15);
                }
            }
        }
        for (int j = 0; j < MAXP; j++) {
            Player *q = &P[j];
            if (j == i || !q->active || q->bubble || q->finished) continue;
            int qx = q->x / FX, qy = q->y / FX;
            if (p->vy > 0 && px + 11 > qx + 1 && px + 1 < qx + 11 && py + 15 >= qy && py + 15 <= qy + 7) {
                p->vy = -96; q->squash = 14; q->vy = 20; sfx_stomp(); rumble(j, 10);
            }
        }
    }
}

static void update_world(void) {
    for (int k = 0; k < nslimes; k++) {
        Slime *s = &slimes[k];
        if (!s->alive) { if (s->dead) s->dead--; continue; }
        s->anim++;
        if ((s->anim & 1) == 0) {
            int nx = s->x + s->vx;
            int ahead = s->vx > 0 ? nx + 15 : nx;
            if (solid_at(ahead, s->y + 6, 0, 0) || !solid_at(ahead, s->y + 13, 1, s->y) || tile_at(ahead, s->y + 13) == T_SPIKE) s->vx = -s->vx;
            else s->x = nx;
        }
    }
    for (int k = 0; k < nmovers; k++) {
        Mover *m = &movers[k];
        m->phase++;
        int t = m->phase % 240; int off = t < 120 ? t : 240 - t;   // 0..120..0
        int o = off * m->range / 120;
        int nx = m->axis ? m->x0 : m->x0 + o, ny = m->axis ? m->y0 - o : m->y0;
        m->dx = nx - m->x; m->dy = ny - m->y; m->x = nx; m->y = ny;
        if (m->phase == 1) { m->dx = m->dy = 0; }
    }
    // camera follows the middle of the group, but never lets the leader run off the
    // right side; anyone left behind the left edge floats back in a bubble
    int lead = -1, sum = 0, cnt = 0;
    for (int i = 0; i < MAXP; i++) if (P[i].active && !P[i].bubble) {
        if (lead < 0 || P[i].x > P[lead].x) lead = i;
        sum += P[i].x / FX; cnt++;
    }
    if (lead >= 0) {
        int target = sum / cnt - 140;
        if (target < P[lead].x / FX - 250) target = P[lead].x / FX - 250;
        if (target > camx) camx += (target - camx + 3) / 4;
        if (camx > LVL_W * TS - SW) camx = LVL_W * TS - SW;
        if (camx < 0) camx = 0;
    }
    for (int i = 0; i < MAXP; i++) {
        Player *p = &P[i];
        if (!p->active || p->bubble || p->finished) continue;
        if (p->x / FX < camx - 4 || (p->y / FX > LVL_H * TS && i != lead)) p->bubble = 1;
    }
    for (int i = 0; i < MAXP; i++) if (rumble_t[i] && !--rumble_t[i]) joypad_set_rumble_active(i, false);
}

/* ------------------------------------------------------------ drawing ---- */
static void draw_level(void) {
    int tx0 = camx / TS, tx1 = (camx + SW) / TS + 1;
    for (int ty = 0; ty < LVL_H; ty++)
        for (int tx = tx0; tx <= tx1 && tx < LVL_W; tx++) {
            int t = tiles[ty][tx];
            int sx = tx * TS - camx, sy = ty * TS;
            if (t != T_EMPTY) {
                const uint16_t *src = (t == T_GROUND && (ty == 0 || tiles[ty - 1][tx] != T_GROUND)) ? grass_px : tile_px[t];
                Slot *sl = find_slot(src, 0, 0);
                if (sl) sprite(sl->ax, sl->ay, TS, TS, sx, sy);
            }
            if (gem_here[ty][tx]) {
                int f = ((frame / 8) + tx) % 4; f = f == 3 ? 1 : f;
                int bob = ((frame / 6 + tx) % 8) < 4 ? 0 : 1;
                blit_art(GEM[f], 10, 10, sx + 3, sy + 3 + bob, 0, 0);
            }
        }
    // checkpoints: little banners
    for (int k = 0; k < ncheck; k++) {
        int sx = checkpoints_x[k] - camx;
        rect(sx + 7, 12 * TS - 4, 2, 20, RGB(230, 230, 230));
        rect(sx + 9, 12 * TS - 4, 8, 6, RGB(255, 200, 60));
    }
    // flag + pole
    int fx = flagx - camx, fy = flagy;
    rect(fx + 7, fy - 56, 3, 72, RGB(235, 235, 240));
    rect(fx + 6, fy - 60, 5, 5, RGB(255, 220, 80));
    int wave = (frame / 6) % 4;
    for (int r = 0; r < 14; r++) rect(fx + 10, fy - 54 + r, 22 - ((r + wave) % 4), 1, (r / 3) % 2 ? RGB(255, 80, 90) : RGB(255, 255, 255));
    // moving platforms
    for (int k = 0; k < nmovers; k++) {
        Mover *m = &movers[k];
        int sx = m->x - camx;
        rect(sx, m->y, 48, 8, RGB(140, 96, 60));
        rect(sx, m->y, 48, 2, RGB(255, 200, 90));
        rect(sx + 4, m->y + 8, 4, 3, RGB(90, 60, 40)); rect(sx + 40, m->y + 8, 4, 3, RGB(90, 60, 40));
    }
    // slimes
    for (int k = 0; k < nslimes; k++) {
        Slime *s = &slimes[k];
        if (s->alive) blit_art(SLIME[(s->anim / 12) & 1], 12, 16, s->x - camx, s->y, s->vx > 0, 0);
        else if (s->dead) rect(s->x - camx + 2, s->y + 9, 12, 3, C_SLIMED);
    }
}

static void draw_player(int i) {
    Player *p = &P[i];
    if (!p->active) return;
    if (p->hurt && (frame & 2)) return;
    int x = p->x / FX - 2 - camx, y = p->y / FX - 1;
    int f = !p->on_ground ? 3 : (p->vx ? 1 + ((p->anim / 6) & 1) : 0);
    if (p->bubble) {
        int r = 13;
        for (int a = -r; a <= r; a++) {
            int h = 0; while ((h + 1) * (h + 1) + a * a <= r * r) h++;
            rect(x + 8 + a, y + 8 - h, 1, 1, RGB(200, 240, 255));
            rect(x + 8 + a, y + 8 + h, 1, 1, RGB(200, 240, 255));
        }
    }
    if (p->squash > 8 && p->on_ground) y += 3;   // squashed by a friend's stomp
    blit_art(HERO[f], 16, 16, x, y, !p->face, i);
    // name tag
    static const char *tag[4] = {"P1", "P2", "P3", "P4"};
    text(tag[i], x + 3, y - 10, 1, HERO_COL[i][0], C_K);
}

static void draw_hud(void) {
    rect(0, 0, SW, 16, RGB(20, 30, 60));
    for (int i = 0; i < MAXP; i++) {
        int x = 6 + i * 78;
        if (!P[i].active) { text("---", x + 14, 5, 1, RGB(90, 100, 130), 0); continue; }
        rect(x, 4, 10, 8, HERO_COL[i][0]);
        char b[16]; int g = P[i].gems;
        b[0] = 'x'; b[1] = '0' + (g / 10) % 10; b[2] = '0' + g % 10; b[3] = 0;
        blit_art(GEM[0], 10, 10, x + 14, 3, 0, 0);
        text(b, x + 27, 5, 1, RGB(255, 255, 255), 0);
        if (P[i].finished) text(P[i].place == 1 ? "1ST" : P[i].place == 2 ? "2ND" : P[i].place == 3 ? "3RD" : "4TH", x + 50, 5, 1, RGB(255, 220, 80), 0);
    }
}

/* -------------------------------------------------------------- game ---- */
enum { S_TITLE, S_PLAY, S_RESULTS };
static int state = S_TITLE, demo = 0, idle = 0, state_t = 0;

static void read_inputs(Input in[MAXP], int prev_btn[MAXP]) {
    joypad_poll();
    for (int i = 0; i < MAXP; i++) {
        memset(&in[i], 0, sizeof in[i]);
        if (!joypad_is_connected(i)) continue;
        joypad_inputs_t j = joypad_get_inputs(i);
        int btn = (j.btn.a ? 1 : 0) | (j.btn.start ? 2 : 0) | (j.btn.b ? 4 : 0);
        in[i].left = j.btn.d_left || j.stick_x < -24;
        in[i].right = j.btn.d_right || j.stick_x > 24;
        in[i].jump = j.btn.a || j.btn.b;
        in[i].jump_pressed = (btn & 5) && !(prev_btn[i] & 5);
        in[i].start_pressed = (btn & 2) && !(prev_btn[i] & 2);
        if (btn || in[i].left || in[i].right) idle = 0;
        prev_btn[i] = btn;
    }
}

static void start_round(int demo_mode) {
    demo = demo_mode;
    if (demo) for (int i = 0; i < MAXP; i++) { P[i].joined = 1; P[i].bot = 1; }
    load_level();
    reset_players();
    state = S_PLAY; state_t = 0;
}

static void draw_title(void) {
    draw_bg(frame);
    // logo
    text_c("SKY HOP", 34, 5, RGB(255, 220, 80), RGB(150, 60, 40));
    text_c("PARTY", 80, 4, RGB(255, 255, 255), RGB(60, 80, 170));
    // the four heroes bouncing on a cloud row
    for (int i = 0; i < MAXP; i++) {
        int x = 84 + i * 40, hop = (frame / 4 + i * 5) % 20; int y = 132 - (hop < 10 ? hop : 20 - hop) * 2;
        rect(x - 6, 150, 28, 6, RGB(250, 252, 255));
        if (P[i].joined) {
            blit_art(HERO[hop < 10 ? 3 : 0], 16, 16, x, y, 0, i);
            text("IN!", x - 1, 160, 1, HERO_COL[i][0], C_K);
        } else {
            rect(x + 2, y + 2, 12, 12, RGB(70, 90, 130));
            text("?", x + 5, y + 5, 1, RGB(200, 210, 240), 0);
        }
    }
    int njoined = 0; for (int i = 0; i < MAXP; i++) njoined += P[i].joined;
    if ((frame / 30) & 1) text_c(njoined ? "PLAYER 1: START TO PLAY" : "PRESS A TO JOIN", 184, 1, RGB(255, 255, 255), C_K);
    text_c("1-4 PLAYERS  -  GRAB GEMS  -  REACH THE FLAG", 204, 1, RGB(230, 240, 255), C_K);
    text_c("A JUMP   STOMP SLIMES AND FRIENDS", 218, 1, RGB(230, 240, 255), C_K);
}

static void draw_results(void) {
    draw_bg(camx);
    rect(40, 30, SW - 80, 180, RGB(20, 30, 60));
    rect(40, 30, SW - 80, 3, RGB(255, 220, 80));
    text_c("RESULTS", 44, 3, RGB(255, 220, 80), C_K);
    int order[MAXP], n = 0;
    for (int i = 0; i < MAXP; i++) if (P[i].active) order[n++] = i;
    for (int a = 0; a < n; a++) for (int b = a + 1; b < n; b++) if (P[order[b]].gems > P[order[a]].gems) { int t = order[a]; order[a] = order[b]; order[b] = t; }
    for (int r = 0; r < n; r++) {
        int i = order[r], y = 82 + r * 28;
        char line[24] = "1  P1   x00";
        line[0] = '1' + r; line[4] = '1' + i;
        line[9] = '0' + (P[i].gems / 10) % 10; line[10] = '0' + P[i].gems % 10;
        blit_art(HERO[r == 0 ? 3 : 0], 16, 16, 70, y - 4, 0, i);
        text(line, 96, y, 2, r == 0 ? RGB(255, 220, 80) : RGB(255, 255, 255), 0);
        blit_art(GEM[0], 10, 10, 192, y + 2, 0, 0);
    }
    if ((frame / 30) & 1) text_c(demo ? "PRESS A TO JOIN" : "PRESS START", 190, 1, RGB(255, 255, 255), 0);
}

extern void __compat_boot(void);
void * volatile __keep_compat_boot = (void *)__compat_boot;   // keep the boot stub linked

int main(void) {
    display_init(RESOLUTION_320x240, DEPTH_16_BPP, 2, GAMMA_NONE, FILTERS_RESAMPLE);
    joypad_init();
    audio_start();
    rng ^= TICKS_READ() ^ (uint32_t)(uintptr_t)__keep_compat_boot;

    HERO_COL[0][0] = RGB(255, 96, 96);  HERO_COL[0][1] = RGB(190, 50, 70);    // red
    HERO_COL[1][0] = RGB(90, 170, 255); HERO_COL[1][1] = RGB(50, 100, 200);   // blue
    HERO_COL[2][0] = RGB(120, 220, 90); HERO_COL[2][1] = RGB(60, 150, 60);    // green
    HERO_COL[3][0] = RGB(255, 205, 70); HERO_COL[3][1] = RGB(210, 140, 40);   // yellow
    C_W = RGB(255, 255, 255); C_K = RGB(24, 20, 36); C_F = RGB(70, 50, 60);
    C_SLIME = RGB(170, 90, 220); C_SLIMED = RGB(110, 50, 160);
    C_GEMY = RGB(120, 240, 255); C_GEMO = RGB(40, 140, 220); C_GEMW = RGB(255, 255, 255);
    make_tiles();
    make_bg();
    for (int pl = 0; pl < 4; pl++) for (int f = 0; f < 4; f++) for (int fl = 0; fl < 2; fl++) atlas_add(HERO[f], HERO[f], NULL, 16, 16, fl, pl);
    for (int f = 0; f < 2; f++) for (int fl = 0; fl < 2; fl++) atlas_add(SLIME[f], SLIME[f], NULL, 12, 16, fl, 0);
    for (int f = 0; f < 3; f++) atlas_add(GEM[f], GEM[f], NULL, 10, 10, 0, 0);
    atlas_add(grass_px, NULL, grass_px, 16, 16, 0, 0);
    for (int t = T_GROUND; t <= T_SPRING; t++) atlas_add(tile_px[t], NULL, tile_px[t], 16, 16, 0, 0);
    data_cache_hit_writeback(atlas, sizeof atlas);
    load_level();

    Input in[MAXP]; int prev[MAXP] = {0};
    while (1) {
        frame++; idle++; state_t++;
        read_inputs(in, prev);

        if (state == S_TITLE) {
            for (int i = 0; i < MAXP; i++) {
                if (in[i].jump_pressed && !P[i].joined) { P[i].joined = 1; P[i].bot = 0; sfx_gem(); }
                if (in[i].start_pressed) {
                    if (!P[i].joined) { P[i].joined = 1; P[i].bot = 0; }
                    start_round(0); sfx_flag(); break;
                }
            }
            if (idle > 60 * 8 && state == S_TITLE) { for (int i = 0; i < MAXP; i++) P[i].joined = 0; start_round(1); }
        } else if (state == S_PLAY) {
            for (int i = 0; i < MAXP; i++) {
                if (demo) {
                    if (in[i].jump_pressed || in[i].start_pressed) {   // a real player interrupts the demo
                        for (int k = 0; k < MAXP; k++) { P[k].joined = 0; P[k].bot = 0; }
                        P[i].joined = 1; state = S_TITLE; idle = 0; break;
                    }
                    bot_input(i, &in[i]);
                } else if (!P[i].active && in[i].start_pressed) {  // drop-in mid round
                    P[i].joined = P[i].active = 1; P[i].bot = 0;
                    int lead = 0; for (int k = 0; k < MAXP; k++) if (P[k].active && P[k].x > P[lead].x) lead = k;
                    P[i].x = P[lead].x - 20 * FX; P[i].y = P[lead].y - 40 * FX;
                }
            }
            if (state == S_PLAY) {
                for (int i = 0; i < MAXP; i++) move_player(i, &in[i]);
                player_interactions();
                update_world();
                if (finish_timer) {
                    finish_timer++;
                    int all = 1; for (int i = 0; i < MAXP; i++) if (P[i].active && !P[i].finished) all = 0;
                    if (all || finish_timer > 60 * 8) { state = S_RESULTS; state_t = 0; }
                }
                if (demo && state_t > 60 * 40) { state = S_RESULTS; state_t = 0; }
            }
        } else if (state == S_RESULTS) {
            int go = 0;
            for (int i = 0; i < MAXP; i++) if (in[i].start_pressed || in[i].jump_pressed) go = 1;
            if (go && state_t > 30) {
                for (int i = 0; i < MAXP; i++) if (demo) { P[i].joined = 0; P[i].bot = 0; }
                state = S_TITLE; idle = 0; demo = 0;
            }
            if (demo && state_t > 60 * 6) { for (int i = 0; i < MAXP; i++) { P[i].joined = 0; P[i].bot = 0; } state = S_TITLE; idle = 0; demo = 0; }
        }

        surface_t *disp = display_get();
        dp_begin(PhysicalAddr(disp->buffer));
        if (state == S_TITLE) draw_title();
        else if (state == S_PLAY) {
            draw_bg(camx);
            draw_level();
            for (int i = MAXP - 1; i >= 0; i--) draw_player(i);
            draw_hud();
            if (demo && (frame / 40) & 1) text_c("DEMO - PRESS A TO JOIN", 226, 1, RGB(255, 255, 255), C_K);
            if (state_t < 90) text_c(state_t < 60 ? "READY?" : "GO!", 100, 4, RGB(255, 220, 80), C_K);
        } else draw_results();
        dp_end();
        display_show(disp);
        audio_fill();
    }
}
