#pragma once

#include <functional>
#include <string>

namespace nf {
// Mono samples at the original model rate. The caller owns both buffers.
// Progress reports 0..100. Exceptions, including cancellation, propagate.
void render(const std::string& path, const float* input, float* output,
            int count, int rate, const std::function<void(int)>& progress);
}
