/* Two independent G1X callbacks. No USB, no simulation of the DSP clock or loader. */
#include <assert.h>
#include <math.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include "sh_params.h"
#include "drive_pair.h"
#ifdef TEST_DRIVE328
#include "compact_kernel.h"
extern const uint32_t drive_weights[DRIVE_WEIGHTS];
static void compare_scalar(void) {
    CompactState slow={0};
    CompactPairState fast={0};
    float w[DRIVE_WEIGHTS],a[COMPACT_MIRROR_HISTORY_FLOATS]={0},b[DRIVE_HISTORY_FLOATS]={0};
    memcpy(w,drive_weights,sizeof(w));
    uint32_t random=8;
    double energy=0,error=0,peak=0;
    for(int i=0;i<65536;i++) {
        float x[2],out[2];
        for(int j=0;j<2;j++) {
            random=random*1664525u+1013904223u;
            x[j]=((int32_t)random)*0x1p-33f;
        }
        drive_process_pair(w,b,&fast,x[0],x[1],out,out+1);
        for(int j=0;j<2;j++) {
            double scalar=compact_process(w,a,&slow,x[j]);
            double dif=out[j]-scalar;
            energy+=scalar*scalar; error+=dif*dif;
            if(fabs(dif)>peak) peak=fabs(dif);
        }
    }
    printf("Drive vs independent scalar kernel: relative RMS %.9g, max error %.9g\n",sqrt(error/energy),peak);
    assert(error<1e-8*energy && peak<1e-3);
}
#endif

void drive(void **instance, void **ctx);
void amp(void **instance, void **ctx);
typedef void (*Callback)(void **,void **);
typedef struct {
    uint32_t state[SH_STATE_GUARD_WORD+2];
    float delay[PAIR_HISTORY_FLOATS+2];
} Unit;
enum { FRAMES=SH_FRAMES, BLOCKS=8192 };
static float stage[BLOCKS][2*FRAMES], reference[BLOCKS][2*FRAMES];
static Unit first,second;

static int size(Unit *u) {
#ifdef TEST_DRIVE328
    if(u==&first) return DRIVE_HISTORY_FLOATS;
#endif
    return PAIR_HISTORY_FLOATS;
}
static void process(Unit *u,Callback f,float *audio,int bypass) {
    uint32_t desc[]={(uintptr_t)&u->delay[1],(uintptr_t)&u->delay[size(u)+1],
                     size(u)*sizeof(float)};
    float knobs[8]={[SH_COEFF_BYPASS]=!bypass,[SH_PARAM_INPUT]=.5f,[SH_PARAM_BASS]=.5f,
                    [SH_PARAM_TREB]=.5f,[SH_PARAM_VOL]=.5f};
    void *inst[]={NULL,knobs,u->state,desc};
    void *bus[]={[SH_CTX_EFF]=audio};
    f(inst,bus);
    assert(u->state[SH_STATE_GUARD_WORD]==SH_STATE_GUARD);
    assert(u->state[SH_STATE_GUARD_WORD+1]==0xbadfaceu);
    assert(u->delay[0]==17 && u->delay[size(u)+1]==17);
    for(int i=0;i<2*FRAMES;i++) assert(isfinite(audio[i]) && fabs(audio[i])<8);
}
static void init(Unit *u,Callback f) {
    assert((uintptr_t)(u+1)<UINT32_MAX);
    memset(u,0,sizeof(*u));
    u->state[SH_STATE_GUARD_WORD]=SH_STATE_GUARD;
    u->state[SH_STATE_GUARD_WORD+1]=0xbadfaceu;
    u->delay[0]=u->delay[size(u)+1]=17;
    float silence[2*FRAMES]={0};
    for(int i=0;i<128;i++) process(u,f,silence,0);
}
static void signal_block(float *buf,int n) {
    for(int i=0;i<FRAMES;i++) {
        int j=n*FRAMES+i;
        // Deterministic, non-musical test signal with level changes.
        float t=(float)j/44100.f;
        buf[i]=buf[FRAMES+i]=(.008f+.02f*(n%7))*sinf(6.2831853f*(35.f*t+1200.f*t*t));
    }
}
int main(void) {
#ifdef TEST_DRIVE328
    compare_scalar();
#endif
    init(&first,drive);
    for(int n=0;n<BLOCKS;n++) {
        signal_block(stage[n],n);
        process(&first,drive,stage[n],n%41==0);
    }
    init(&second,amp);
    for(int n=0;n<BLOCKS;n++) {
        memcpy(reference[n],stage[n],sizeof(stage[n]));
        process(&second,amp,reference[n],n%97==0);
    }
    init(&first,drive); init(&second,amp);
    double power=0,peak=0;
    for(int n=0;n<BLOCKS;n++) {
        float buf[2*FRAMES]; signal_block(buf,n);
        process(&first,drive,buf,n%41==0);
        assert(!memcmp(buf,stage[n],sizeof(buf)));
        process(&second,amp,buf,n%97==0);
        assert(!memcmp(buf,reference[n],sizeof(buf)));
        for(int i=0;i<FRAMES;i++) {
            power+=buf[i]*buf[i];
            if(fabs(buf[i])>peak) peak=fabs(buf[i]);
        }
    }
    assert(power>0);
    printf("%d input samples, two-pass == interleaved, guards OK, RMS %.6f peak %.6f\n",
        BLOCKS*FRAMES,sqrt(power/(BLOCKS*FRAMES)),peak);
}
