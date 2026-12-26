#pragma once
#include <functional>

namespace nf {
// x and y are aligned 44,100 Hz mono streams. The last 9 s are never used to
// fit weights or select a checkpoint. The caller validates that interval.
// w points to 659 floats. Supply all zeros for independent training, or an
// existing compatible initial model. Only success replaces w. The callback
// runs on the caller's thread with percentage and best tuning ESR.
void train(const float *x, const float *y, int count, float *w, int steps,
           const std::function<void(int,float)>& progress);
// Same contract as train, with exactly 328 floats for two channels.
void trainDrive(const float *x,const float *y,int count,float *w,int steps,
                const std::function<void(int,float)>& progress);
}
