#ifndef NF_DRIVE_PAIR_H
#define NF_DRIVE_PAIR_H
#include "compact_pair.h"
#define DRIVE_WEIGHTS 328
#define DRIVE_HISTORY_FLOATS 3346
/* Two-channel Compact, 14 residual layers and an 8-tap head.
 * The caller owns the zeroed history and cursor state. */
void drive_process_pair(const float *w, float *history, CompactPairState *s,
                        float x0,float x1,float *out0,float *out1);
#endif
