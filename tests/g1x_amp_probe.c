/* Offline callback and independent cabinet, with a synthetic host descriptor.
 * The test runner links the generated header, weights and FIR implementation. */
#include <assert.h>
#include <math.h>
#include <stdio.h>
#include <string.h>
#include "amp.c"
#include "fir.h"
#include "test_weights.h"

static uint32_t storage[SH_STATE_GUARD_WORD + 2];
static float history[PAIR_HISTORY_FLOATS + 2];
static float bus[2 * SH_FRAMES];
static float coeff[8];
static uint32_t desc[3];
static void *instance[] = {NULL, coeff, storage, desc};
static void *ctx[] = {NULL, bus};

static void init(void)
{
    memset(storage, 0, sizeof(storage));
    storage[SH_STATE_GUARD_WORD] = SH_STATE_GUARD;
    storage[SH_STATE_GUARD_WORD+1] = 0x7efeca11u;
    history[0] = history[PAIR_HISTORY_FLOATS+1] = 444.0f;
    assert((uintptr_t)(history + PAIR_HISTORY_FLOATS + 1) <= UINT32_MAX);
    desc[0] = (uint32_t)(uintptr_t)(history + 1);
    desc[1] = (uint32_t)(uintptr_t)(history + PAIR_HISTORY_FLOATS + 1);
    desc[2] = HISTORY_BYTES;
    coeff[0] = 1;
    coeff[1] = coeff[2] = coeff[4] = NAN;
    coeff[3] = coeff[5] = coeff[6] = coeff[7] = 0.5f;
}

static void process(void)
{
    SH_AUDIO_FN(instance, ctx);
    assert(storage[SH_STATE_GUARD_WORD] == SH_STATE_GUARD);
    assert(storage[SH_STATE_GUARD_WORD+1] == 0x7efeca11u);
    assert(history[0] == 444.0f && history[PAIR_HISTORY_FLOATS+1] == 444.0f);
    for (int i=0; i<32; ++i) assert(isfinite(bus[i]));
}

static void signal_block(unsigned n)
{
    for (int i=0; i<16; ++i) {
        bus[i] = (float)((int)((n*16+i)%37)-18)/64;
        bus[16+i] = (float)((int)((n*16+i)%47)-23)/128;
    }
}

enum { BLOCKS=128, SAMPLES=16*BLOCKS };
static void render(float *out, int knob, float value)
{
    init();
    coeff[knob] = value;
    for (int n=0; n<113; ++n) {
        signal_block(n);
        process();
        for (int i=0; i<32; ++i) assert(bus[i] == 0);
    }
    for (int n=0; n<BLOCKS; ++n) {
        signal_block(n);
        process();
        assert(!memcmp(bus, bus+16, 16*sizeof(float)));
        memcpy(out+n*16, bus, 16*sizeof(float));
    }
}

int main(void)
{
    static float base[SAMPLES], changed[SAMPLES], wet[SAMPLES];
    static N2ZCab ir;
    const float taps[] = {0.625f, -0.25f, 0.0625f};
    float dry[32];
    render(base, SH_PARAM_VOL, 0.5f);
    for (int k=3; k<=7; ++k) {
        if (k==4) continue;
        render(changed, k, 0.0f);
        assert(memcmp(changed, base, sizeof(base)));
        if (k==7) for (int i=0; i<SAMPLES; ++i) assert(changed[i] == 0);
    }
    render(changed, SH_PARAM_VOL, 0.25f);
    for (int i=0; i<SAMPLES; ++i) assert(changed[i] == base[i]*0.5f);
    assert(n2z_cab_load(&ir, taps, 3));
    for (int n=0; n<BLOCKS; ++n)
        n2z_cab_process(&ir, base+16*n, wet+16*n, 16, n==10);
    for (int i=2; i<SAMPLES; ++i) {
        float expected = i/16==10 ? base[i] : taps[0]*base[i]+taps[1]*base[i-1]+taps[2]*base[i-2];
        assert(fabsf(wet[i]-expected)<1e-6f);
    }
    signal_block(8);
    memcpy(dry,bus,sizeof(bus));
    coeff[0] = 0;
    process();
    assert(!memcmp(dry,bus,sizeof(bus)));
    coeff[0] = 1;
    desc[2] -= 4;
    desc[1] -= 4;
    process();
    assert(!memcmp(dry,bus,sizeof(bus)));
    init();
    coeff[3] = NAN;
    process();
    assert(!memcmp(dry,bus,sizeof(bus)));
    init();
    storage[SH_STATE_GUARD_WORD] = 0;
    SH_AUDIO_FN(instance,ctx);
    assert(!memcmp(dry,bus,sizeof(bus)));
    init();
    process();
    ((AmpState *)storage)->net.layer_pos[0] = UINT16_MAX;
    process();
    assert(((AmpState *)storage)->cleared == CLEAR_WORDS);
    puts("PASS four controls, stereo bypass, separate IR, invalid state, history bounds");
    return 0;
}
