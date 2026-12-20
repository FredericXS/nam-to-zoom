#ifndef N2Z_STANDALONE_FIR_H
#define N2Z_STANDALONE_FIR_H

#include <stddef.h>

/* Mono reference for independent 44.1 kHz cabinet IR processing.
 * The host limit mirrors load_ir() and is not a hardware budget. */
#define N2Z_IR_MAX_TAPS 1536

typedef struct {
    size_t count;
    size_t position;
    float taps[N2Z_IR_MAX_TAPS];
    float history[N2Z_IR_MAX_TAPS];
} N2ZCab;

/* Call off the audio thread. Failure leaves the previous IR and tail intact. */
int n2z_cab_load(N2ZCab *cab, const float *taps, size_t count);
void n2z_cab_reset(N2ZCab *cab);
/* Allows in-place processing. Bypass keeps the delay line warm. */
void n2z_cab_process(N2ZCab *cab, const float *in, float *out, size_t frames, int bypass);

#endif
