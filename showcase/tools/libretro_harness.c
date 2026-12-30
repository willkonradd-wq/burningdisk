// Minimal headless libretro frontend for testing N64 ROMs on mupen64plus-next.
// usage: run core.so rom.z64 frames out_prefix shot_frames(csv) [input_script] [rdp]
// input_script lines: "<from_frame> <to_frame> <port> <buttons...>" buttons: U D L R A B Z S(start) LT RT
//   or "<from> <to> <port> stick <x> <y>"
#include <dlfcn.h>
#include <unistd.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include <stdbool.h>
#include "libretro.h"
#include <EGL/egl.h>
#include <GL/gl.h>
static struct retro_hw_render_callback *hw; static int use_hw;
static EGLDisplay edpy; static EGLContext ectx; static EGLSurface esurf;
static uint8_t *hwpix; static unsigned hww, hwh;
static uintptr_t get_fb(void) { return 0; }
static retro_proc_address_t get_proc(const char *sym) { return (retro_proc_address_t)eglGetProcAddress(sym); }
static int egl_init(void) {
    edpy = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    if (!eglInitialize(edpy, NULL, NULL)) { fprintf(stderr, "egl init failed\n"); return 0; }
    EGLint ca[] = { EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_DEPTH_SIZE, 24, EGL_STENCIL_SIZE, 8, EGL_RENDERABLE_TYPE, EGL_OPENGL_BIT, EGL_NONE };
    EGLConfig cfg; EGLint n; eglChooseConfig(edpy, ca, &cfg, 1, &n); if (n < 1) { fprintf(stderr, "no egl config\n"); return 0; }
    EGLint sa[] = { EGL_WIDTH, 640, EGL_HEIGHT, 480, EGL_NONE };
    esurf = eglCreatePbufferSurface(edpy, cfg, sa);
    eglBindAPI(EGL_OPENGL_API);
    EGLint xa[] = { EGL_CONTEXT_MAJOR_VERSION, 3, EGL_CONTEXT_MINOR_VERSION, 3, EGL_CONTEXT_OPENGL_PROFILE_MASK, EGL_CONTEXT_OPENGL_CORE_PROFILE_BIT, EGL_NONE };
    ectx = eglCreateContext(edpy, cfg, EGL_NO_CONTEXT, xa);
    if (!ectx) { EGLint xb[] = { EGL_NONE }; ectx = eglCreateContext(edpy, cfg, EGL_NO_CONTEXT, xb); }
    eglMakeCurrent(edpy, esurf, esurf, ectx);
    fprintf(stderr, "GL: %s\n", (const char *)glGetString(GL_RENDERER));
    return 1;
}

static const char *rdp = "angrylion";
static char opt_key[256][96], opt_val[256][96]; static int nopt;
static const char *opt_default(const char *k) { for (int i = 0; i < nopt; i++) if (!strcmp(opt_key[i], k)) return opt_val[i]; return NULL; }
static unsigned fmt = RETRO_PIXEL_FORMAT_0RGB1555;
static const void *last; static unsigned lw, lh; static size_t lpitch;
static int frame;
typedef struct { int a, b, port; uint16_t mask; int sx, sy, stick; } Ev;
static Ev evs[4096]; static int nev;

static void logcb(enum retro_log_level l, const char *f, ...) {
    if (l < RETRO_LOG_INFO && !getenv("DBG")) return;
    va_list ap; va_start(ap, f); vfprintf(stderr, f, ap); va_end(ap);
}

static bool env(unsigned cmd, void *data) {
    if (getenv("ENVLOG")) fprintf(stderr, "env %u\n", cmd & 0xffff);
    switch (cmd) {
    case RETRO_ENVIRONMENT_GET_LOG_INTERFACE: ((struct retro_log_callback *)data)->log = logcb; return true;
    case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT: fmt = *(const enum retro_pixel_format *)data; return true;
    case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY:
    case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY: *(const char **)data = "/tmp"; return true;
    case RETRO_ENVIRONMENT_GET_VARIABLE: {
        struct retro_variable *v = data;
        if (!strcmp(v->key, "mupen64plus-rdp-plugin")) { v->value = rdp; return true; }
        if (!strcmp(v->key, "mupen64plus-rsp-plugin")) { v->value = "parallel"; return true; }
        if (!strcmp(v->key, "mupen64plus-cpucore")) { v->value = getenv("CPUCORE") ? getenv("CPUCORE") : "dynamic_recompiler"; return true; }
        if (!strcmp(v->key, "mupen64plus-43screensize")) { v->value = "320x240"; return true; }
        v->value = opt_default(v->key); if (getenv("VARLOG")) fprintf(stderr, "var %s = %s\n", v->key, v->value ? v->value : "(null)"); return v->value != NULL;
    }
    case RETRO_ENVIRONMENT_SET_HW_RENDER:
        if (!getenv("GL")) return false;
        hw = data; hw->get_current_framebuffer = get_fb; hw->get_proc_address = get_proc; use_hw = 1;
        fprintf(stderr, "hw render requested: type %d %u.%u\n", hw->context_type, hw->version_major, hw->version_minor);
        return egl_init();
    case RETRO_ENVIRONMENT_GET_CORE_OPTIONS_VERSION: *(unsigned *)data = 0; return true;
    case RETRO_ENVIRONMENT_SET_VARIABLES: {
        for (const struct retro_variable *v = data; v->key; v++) {
            const char *semi = strchr(v->value, ';'); if (!semi) continue;
            semi++; while (*semi == ' ') semi++;
            const char *bar = strchr(semi, '|'); size_t n = bar ? (size_t)(bar - semi) : strlen(semi);
            snprintf(opt_key[nopt], 96, "%s", v->key); snprintf(opt_val[nopt], 96, "%.*s", (int)n, semi); nopt++;
        }
        return true;
    }
    case RETRO_ENVIRONMENT_GET_CAN_DUPE: *(bool *)data = true; return true;
    default: return false;
    }
}
static void video(const void *d, unsigned w, unsigned h, size_t p) {
    if (d == RETRO_HW_FRAME_BUFFER_VALID) {
        if (!hwpix || hww != w || hwh != h) { free(hwpix); hwpix = malloc(w * h * 4); hww = w; hwh = h; }
        uint8_t *tmp = malloc(w * h * 4);
        glReadPixels(0, 0, w, h, GL_BGRA, GL_UNSIGNED_BYTE, tmp);
        for (unsigned y = 0; y < h; y++) memcpy(hwpix + y * w * 4, tmp + (h - 1 - y) * w * 4, w * 4);
        free(tmp);
        last = hwpix; lw = w; lh = h; lpitch = w * 4; fmt = RETRO_PIXEL_FORMAT_XRGB8888; return;
    }
    if (d) { last = d; lw = w; lh = h; lpitch = p; }
}
static void asample(int16_t l, int16_t r) {}
static FILE *wav; static size_t abatch(const int16_t *d, size_t n) { if (getenv("WAV")) { if (!wav) wav = fopen(getenv("WAV"), "wb"); fwrite(d, 4, n, wav); } return n; }
static void poll(void) {}
static int16_t state(unsigned port, unsigned dev, unsigned idx, unsigned id) {
    int16_t r = 0;
    for (int i = 0; i < nev; i++) {
        Ev *e = &evs[i];
        if (e->port != (int)port || frame < e->a || frame > e->b) continue;
        if (dev == RETRO_DEVICE_JOYPAD && !e->stick) {
            if (id == RETRO_DEVICE_ID_JOYPAD_MASK) r |= e->mask;
            else if (e->mask & (1 << id)) r = 1;
        } else if (dev == RETRO_DEVICE_ANALOG && e->stick && idx == RETRO_DEVICE_INDEX_ANALOG_LEFT) {
            r = id == RETRO_DEVICE_ID_ANALOG_X ? e->sx : e->sy;
        }
    }
    return r;
}

static void dump(const char *prefix) {
    if (!last) { fprintf(stderr, "no frame yet at %d\n", frame); return; }
    char name[512]; snprintf(name, sizeof name, "%s%05d.ppm", prefix, frame);
    FILE *f = fopen(name, "wb"); fprintf(f, "P6 %u %u 255\n", lw, lh);
    for (unsigned y = 0; y < lh; y++) {
        const uint8_t *row = (const uint8_t *)last + y * lpitch;
        for (unsigned x = 0; x < lw; x++) {
            uint8_t px[3];
            if (fmt == RETRO_PIXEL_FORMAT_XRGB8888) { uint32_t v = ((const uint32_t *)row)[x]; px[0] = v >> 16; px[1] = v >> 8; px[2] = v; }
            else if (fmt == RETRO_PIXEL_FORMAT_RGB565) { uint16_t v = ((const uint16_t *)row)[x]; px[0] = (v >> 11) << 3; px[1] = ((v >> 5) & 63) << 2; px[2] = (v & 31) << 3; }
            else { uint16_t v = ((const uint16_t *)row)[x]; px[0] = ((v >> 10) & 31) << 3; px[1] = ((v >> 5) & 31) << 3; px[2] = (v & 31) << 3; }
            fwrite(px, 1, 3, f);
        }
    }
    fclose(f);
}

int main(int argc, char **argv) {
    if (argc < 6) { fprintf(stderr, "usage\n"); return 1; }
    if (argc > 7) rdp = argv[7];
    if (argc > 6 && argv[6][0]) {
        FILE *s = fopen(argv[6], "r"); char line[256];
        while (s && fgets(line, sizeof line, s)) {
            Ev e = {0}; char rest[200] = "";
            if (sscanf(line, "%d %d %d %199[^\n]", &e.a, &e.b, &e.port, rest) < 3) continue;
            if (!strncmp(rest, "stick", 5)) { e.stick = 1; sscanf(rest + 5, "%d %d", &e.sx, &e.sy); }
            for (char *t = strtok(rest, " "); t && !e.stick; t = strtok(NULL, " ")) {
                if (!strcmp(t, "U")) e.mask |= 1 << RETRO_DEVICE_ID_JOYPAD_UP;
                if (!strcmp(t, "D")) e.mask |= 1 << RETRO_DEVICE_ID_JOYPAD_DOWN;
                if (!strcmp(t, "L")) e.mask |= 1 << RETRO_DEVICE_ID_JOYPAD_LEFT;
                if (!strcmp(t, "R")) e.mask |= 1 << RETRO_DEVICE_ID_JOYPAD_RIGHT;
                if (!strcmp(t, "A")) e.mask |= 1 << RETRO_DEVICE_ID_JOYPAD_B;      // N64 A = retro B
                if (!strcmp(t, "B")) e.mask |= 1 << RETRO_DEVICE_ID_JOYPAD_Y;      // N64 B = retro Y
                if (!strcmp(t, "S")) e.mask |= 1 << RETRO_DEVICE_ID_JOYPAD_START;
                if (!strcmp(t, "Z")) e.mask |= 1 << RETRO_DEVICE_ID_JOYPAD_L2;
            }
            evs[nev++] = e;
        }
        if (s) fclose(s);
    }
    void *h = dlopen(argv[1], RTLD_NOW); if (!h) { fprintf(stderr, "%s\n", dlerror()); return 1; }
#define S(n) typeof(&n) p_##n = dlsym(h, #n)
    S(retro_set_environment); S(retro_set_video_refresh); S(retro_set_audio_sample); S(retro_set_audio_sample_batch);
    S(retro_set_input_poll); S(retro_set_input_state); S(retro_init); S(retro_load_game); S(retro_run); S(retro_get_system_av_info); S(retro_set_controller_port_device);
    p_retro_set_environment(env); p_retro_set_video_refresh(video); p_retro_set_audio_sample(asample);
    p_retro_set_audio_sample_batch(abatch); p_retro_set_input_poll(poll); p_retro_set_input_state(state);
    fprintf(stderr,"init\n"); p_retro_init(); fprintf(stderr,"inited\n");
    FILE *rf = fopen(argv[2], "rb"); fseek(rf, 0, SEEK_END); long sz = ftell(rf); fseek(rf, 0, SEEK_SET);
    void *buf = malloc(sz); fread(buf, 1, sz, rf); fclose(rf);
    struct retro_game_info gi = { argv[2], buf, (size_t)sz, NULL };
    if (!p_retro_load_game(&gi)) { fprintf(stderr, "load failed\n"); return 1; }
    { struct retro_system_av_info av; p_retro_get_system_av_info(&av); fprintf(stderr, "av %ux%u %.2ffps %.0fHz\n", av.geometry.base_width, av.geometry.base_height, av.timing.fps, av.timing.sample_rate); }
    for (unsigned port = 0; port < 4; port++) p_retro_set_controller_port_device(port, RETRO_DEVICE_JOYPAD);
    if (use_hw && hw->context_reset) hw->context_reset();
    fprintf(stderr,"loaded\n"); int frames = atoi(argv[3]);
    char shots[4096]; strncpy(shots, argv[5], sizeof shots - 1);
    int want[512], nw = 0; for (char *t = strtok(shots, ","); t; t = strtok(NULL, ",")) want[nw++] = atoi(t);
    for (frame = 0; frame <= frames; frame++) {
        p_retro_run(); if (frame % 20 == 0) fprintf(stderr, "frame %d %ux%u\n", frame, lw, lh);
        for (int i = 0; i < nw; i++) if (want[i] == frame) dump(argv[4]);
        if (getenv("STEP") && frame >= atoi(getenv("FROM")) && (frame % atoi(getenv("STEP"))) == 0) dump(argv[4]);
    }
    fprintf(stderr, "done %d frames, last %ux%u\n", frames, lw, lh);
    _exit(0);
}
