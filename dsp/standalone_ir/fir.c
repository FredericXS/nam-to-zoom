#include "fir.h"
#include <math.h>
#include <string.h>

void n2z_cab_reset(N2ZCab *cab) {
    memset(cab->history, 0, sizeof cab->history);
    cab->position = 0;
}

int n2z_cab_load(N2ZCab *cab, const float *taps, size_t count) {
    int nonzero = 0;
    if (!cab || !taps || count == 0 || count > N2Z_IR_MAX_TAPS)
        return 0;
    for (size_t i = 0; i < count; ++i) {
        if (!isfinite(taps[i]))
            return 0;
        nonzero |= taps[i] != 0.0f;
    }
    if (!nonzero)
        return 0;
    memmove(cab->taps, taps, count * sizeof(float));
    cab->count = count;
    n2z_cab_reset(cab);
    return 1;
}

void n2z_cab_process(N2ZCab *cab, const float *in, float *out, size_t frames, int bypass) {
    const size_t n = cab->count;
    if (!n) {
        if (frames) memmove(out, in, frames * sizeof(float));
        return;
    }
    for (size_t frame = 0; frame < frames; ++frame) {
        float dry = in[frame];
        size_t p = cab->position ? cab->position - 1 : n - 1;
        cab->position = p;
        cab->history[p] = dry;
        if (bypass) {
            out[frame] = dry;
            continue;
        }
        /* Split at the ring boundary to avoid division in either inner loop. */
        float sum = 0.0f;
        for (size_t k = 0; k < n - p; ++k)
            sum += cab->history[p + k] * cab->taps[k];
        for (size_t k = 0; k < p; ++k)
            sum += cab->history[k] * cab->taps[n - p + k];
        out[frame] = sum;
    }
}
