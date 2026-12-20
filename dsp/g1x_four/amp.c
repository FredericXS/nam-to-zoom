/* Single-capture G1X FOUR prototype. The host buffer layout is unverified
 * on the pedal. This file is for offline compilation and callback replay. */
#include <stdint.h>
#include "sh_params.h"
#define COMPACT_CHANNELS 3
#include "compact_kernel.h"
#include "compact_pair.h"
#define G1X_INLINE_PAIR 1
#pragma FUNC_ALWAYS_INLINE(compact_process_pair)
#include "compact_pair.c"

#if SH_NUM_PARAMS != 4 || SH_FRAMES != 16 || SH_CH_B_OFFSET != SH_FRAMES
#error Unexpected single-page model layout
#endif

#define ACTIVE_TAG 0x47315841u
#define HISTORY_BYTES (PAIR_HISTORY_FLOATS * sizeof(float))
#define CLEAR_WORDS 512u

typedef struct {
    CompactPairState net;
    float low, upper;
    uintptr_t base;
    uint32_t span, cleared, warmed, tag;
} AmpState;
typedef char StateFits[(sizeof(AmpState) <= SH_STATE_BYTES) ? 1 : -1];
extern const uint32_t N2ZBankWeights[PAIR_WEIGHTS];

#ifdef __TI_COMPILER_VERSION__
#pragma FUNC_ALWAYS_INLINE(safe)
#pragma FUNC_ALWAYS_INLINE(normalized)
#pragma FUNC_ALWAYS_INLINE(positions_valid)
#pragma FUNC_ALWAYS_INLINE(restart)
#endif
static int normalized(float x) { return x >= 0.0f && x <= 1.0f; }
static float safe(float x) { return x > -8.0f && x < 8.0f ? x : 0.0f; }

static int positions_valid(const CompactPairState *net)
{
    unsigned int i;
    for (i = 0; i < PAIR_LAYERS; ++i) {
        if (net->layer_pos[i] >= 2u * pair_dilations[i] + 2u)
            return 0;
    }
    return net->head_pos <= COMPACT_HEAD_KERNEL;
}

static void restart(AmpState *s, uintptr_t base, uint32_t span)
{
    unsigned int i;
    for (i = 0; i < PAIR_LAYERS; ++i) s->net.layer_pos[i] = 0;
    s->net.head_pos = 0;
    s->low = s->upper = 0.0f;
    s->base = base;
    s->span = span;
    s->warmed = s->cleared = 0;
    s->tag = ACTIVE_TAG;
}

/* Four normalized controls. No model selector, host parameter callbacks,
 * cabinet processing or scratch access outside the declared delay span. */
void SH_AUDIO_FN(void **instance, void **ctx)
{
    const float *weights = (const float *)N2ZBankWeights;
    const float *p;
    const uint32_t *desc;
    float *bus, *history;
    float fade, input, bass, treble, volume;
    uintptr_t base, end;
    uint32_t span;
    AmpState *s;
    unsigned int i, j;

    if (!instance || !ctx || !instance[1] || !instance[2] || !instance[3] || !ctx[SH_CTX_EFF])
        return;
    p = (const float *)instance[1];
    s = (AmpState *)instance[2];
    desc = (const uint32_t *)instance[3];
    bus = (float *)ctx[SH_CTX_EFF];
    if ((((uintptr_t)p | (uintptr_t)s | (uintptr_t)desc | (uintptr_t)bus) & 3u) ||
        ((const uint32_t *)s)[SH_STATE_GUARD_WORD] != SH_STATE_GUARD)
        return;
    base = desc[0]; end = desc[1]; span = desc[2];
    fade = p[SH_COEFF_BYPASS];
    input = p[SH_PARAM_INPUT]; bass = p[SH_PARAM_BASS];
    treble = p[SH_PARAM_TREB]; volume = p[SH_PARAM_VOL];
    if (!base || (base & 3u) || end <= base || end - base != span || span < HISTORY_BYTES ||
        !normalized(fade) || !normalized(input) || !normalized(bass) ||
        !normalized(treble) || !normalized(volume)) {
        s->tag = 0;
        return;
    }
    history = (float *)base;
    if (s->tag != ACTIVE_TAG || s->base != base || s->span != span ||
        s->cleared > PAIR_HISTORY_FLOATS || s->warmed > COMPACT_RECEPTIVE_FIELD ||
        !positions_valid(&s->net))
        restart(s, base, span);

    /* Bound initialization work per block. Preserve the dry signal in bypass. */
    if (s->cleared < PAIR_HISTORY_FLOATS || s->warmed < COMPACT_RECEPTIVE_FIELD) {
        if (s->cleared < PAIR_HISTORY_FLOATS) {
            for (i = 0; i < CLEAR_WORDS && s->cleared < PAIR_HISTORY_FLOATS; ++i)
                history[s->cleared++] = 0.0f;
        } else {
            for (i = 0; i < SH_FRAMES && s->warmed < COMPACT_RECEPTIVE_FIELD; i += 2) {
                float a, b;
                compact_process_pair(weights, history, &s->net, 0, 0, &a, &b);
                s->warmed += 2;
            }
        }
        for (i = 0; i < 2 * SH_FRAMES; ++i) bus[i] = safe(bus[i]) * (1.0f - fade);
        return;
    }

    for (i = 0; i < SH_FRAMES; i += 2) {
        float wet[2];
        float *left = bus + i, *right = left + SH_CH_B_OFFSET;
        compact_process_pair(weights, history, &s->net,
            (safe(left[0]) + safe(right[0])) * input,
            (safe(left[1]) + safe(right[1])) * input, wet, wet + 1);
        for (j = 0; j < 2; ++j) {
            float y = wet[j];
            if (!(y > -8.0f && y < 8.0f)) {
                s->tag = 0;
                if (fade != 0) {
                    unsigned int k;
                    for (k = 0; k < 2 * SH_FRAMES; ++k) bus[k] = 0;
                }
                return;
            }
            s->low += 0.034992074f * (y - s->low);
            s->upper += 0.299660207f * (y - s->upper);
            /* Flat at the center detents. Mid gain is fixed at unity. */
            y += (2 * bass - 1) * s->low + (2 * treble - 1) * (y - s->upper);
            y *= 2 * volume;
            if (fade == 1.0f) {
                left[j] = right[j] = safe(y);
            } else if (fade != 0.0f) {
                left[j] = safe(safe(left[j]) * (1 - fade) + y * fade);
                right[j] = safe(safe(right[j]) * (1 - fade) + y * fade);
            }
        }
    }
}
