/* Standalone mono cabinet callback. Offline prototype only.
 * Each block requires its own instance, guard and history descriptor.
 * Coefficients are bound at compile time. No WAV reader or host library. */
#include <stdint.h>
#include "fir.h"

#if G1X_CAB_TAPS < 1 || G1X_CAB_TAPS > N2Z_IR_MAX_TAPS
#error Invalid cabinet length
#endif

extern const float G1XCabCoefficients[G1X_CAB_TAPS];
typedef struct {
    uintptr_t base;
    uint32_t span, pos, filled, tag;
} CabState;
#define CAB_TAG 0x47314952u

/* Same provisional 128-byte state, 16-frame bus and bypass conventions
 * as the amp. No amp coefficients, selector or weights are shared. */
void n2z_g1x_cab(void **instance, void **ctx)
{
    CabState *s;
    const uint32_t *desc;
    float *bus, *ring;
    float fade;
    unsigned i;
    if (!instance || !ctx || !instance[1] || !instance[2] || !instance[3] || !ctx[1])
        return;
    s = (CabState *)instance[2];
    desc = (const uint32_t *)instance[3];
    bus = (float *)ctx[1];
    if ((((uintptr_t)instance[1] | (uintptr_t)s | (uintptr_t)desc | (uintptr_t)bus) & 3u) ||
        ((const uint32_t *)s)[32] != 0x57464731u)
        return;
    fade = ((const float *)instance[1])[0];
    if (!desc[0] || (desc[0] & 3u) || desc[1] <= desc[0] ||
        desc[1] - desc[0] != desc[2] || desc[2] < sizeof(G1XCabCoefficients) ||
        !(fade >= 0 && fade <= 1)) {
        s->tag = 0;
        return;
    }
    if (s->tag != CAB_TAG || s->base != desc[0] || s->span != desc[2] ||
        s->pos >= G1X_CAB_TAPS || s->filled > G1X_CAB_TAPS) {
        s->base = desc[0];
        s->span = desc[2];
        s->pos = s->filled = 0;
        s->tag = CAB_TAG;
    }
    ring = (float *)s->base;
    for (i = 0; i < 16; ++i) {
        float l = bus[i], r = bus[i+16];
        float mono = (l + r) * 0.5f;
        float wet;
        unsigned k, first;
        s->pos = s->pos ? s->pos - 1 : G1X_CAB_TAPS - 1;
        ring[s->pos] = mono > -8 && mono < 8 ? mono : 0;
        /* Ignore stale delay RAM until overwritten, even across bypass. */
        if (s->filled < G1X_CAB_TAPS) ++s->filled;
        if (fade == 0) continue;
        first = G1X_CAB_TAPS - s->pos;
        if (first > s->filled) first = s->filled;
        wet = 0;
        for (k = 0; k < first; ++k)
            wet += ring[s->pos + k] * G1XCabCoefficients[k];
        for (k = first; k < s->filled; ++k)
            wet += ring[k-first] * G1XCabCoefficients[k];
        if (!(wet > -8 && wet < 8)) wet = 0;
        if (fade == 1) {
            bus[i] = bus[i+16] = wet;
        } else {
            bus[i] = (l > -8 && l < 8 ? l : 0) * (1 - fade) + wet * fade;
            bus[i+16] = (r > -8 && r < 8 ? r : 0) * (1 - fade) + wet * fade;
        }
    }
}
