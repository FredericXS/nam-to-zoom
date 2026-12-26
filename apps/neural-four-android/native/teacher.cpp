// In-memory equivalent of the pinned nam2zoom reference/nam_a2 renderer.
// All model evaluation and prewarming use NAM Core, including its A2 fast path.
#include "teacher.h"
#include "NAM/get_dsp.h"
#include "NAM/slimmable.h"
#include <algorithm>
#include <cmath>
#include <fstream>
#include <cstdint>
#include <stdexcept>

namespace nf {
namespace {
using Json = nlohmann::json;
void require(bool ok) {
    if (!ok) throw std::runtime_error("Modelo NAM inválido ou incompatível com a conversão local");
}

int dim(const Json& n, int limit = 64) {
    require(n.is_number_integer() && n >= 1 && n <= limit);
    return n.get<int>();
}

bool flag(const Json& n) {
    require(n.is_boolean());
    return n.get<bool>();
}

bool unset(const Json& item, const char* field) {
    return !item.contains(field) || item.at(field).is_null();
}

// Limit history, block scratch and parameters across the complete model,
// including inactive submodels. NAM Core RingBuffer::Reset uses
// channels * (2 * lookback + block). Reserve extra matrices per layer.
struct Budget {
    int64_t remaining = 3 * 1024 * 1024; // 12 MiB of float storage
    void charge(int64_t floats) {
        require(floats >= 0 && floats <= remaining);
        remaining -= floats;
    }
};

// Core's generic WaveNet and LSTM readers consume iterators. Check every
// dimension and exact stream length before any reader sees caller data.
size_t waveWeights(const Json& cfg, Budget& budget) {
    const auto& layers = cfg.at("layers");
    require(layers.is_array() && !layers.empty() && layers.size() <= 4 &&
            cfg.at("head_scale").is_number() && unset(cfg,"head") && unset(cfg,"condition_dsp"));
    size_t expected = 1; // final head scale
    int previous = 1, previousHead = 0, history = 0;
    for (const auto& layer : layers) {
        const int c = dim(layer.at("channels"));
        const int b = layer.contains("bottleneck") ? dim(layer.at("bottleneck")) : c;
        require(dim(layer.at("input_size")) == previous && dim(layer.at("condition_size")) == 1 &&
                (!previousHead || previousHead == c) && unset(layer,"slimmable"));
        for (auto key : {"groups_input", "groups_input_mixin"})
            require(!layer.contains(key) || dim(layer.at(key)) == 1);
        for (auto key : {"conv_pre_film","conv_post_film","input_mixin_pre_film",
                         "input_mixin_post_film","activation_pre_film","activation_post_film",
                         "layer1x1_post_film","head1x1_post_film"}) {
            if (layer.contains(key)) {
                const auto& film = layer.at(key);
                require(film == false || (film.is_object() && !flag(film.at("active"))));
            }
        }
        bool residual = true, project = false;
        int skip = b;
        if (layer.contains("layer1x1")) {
            const auto& obj = layer.at("layer1x1");
            residual = flag(obj.at("active"));
            require(dim(obj.at("groups")) == 1 && (residual || b == c));
        }
        if (layer.contains("head1x1")) {
            const auto& obj = layer.at("head1x1");
            project = flag(obj.at("active"));
            require(dim(obj.at("groups")) == 1);
            const int width = dim(obj.at("out_channels"));
            if (project) skip = width;
        }
        require(!previousHead || previousHead == skip);
        expected += previous * c;
        previous = c;
        const auto& ds = layer.at("dilations");
        require(ds.is_array() && !ds.empty() && ds.size() <= 64);
        const bool separate = layer.contains("kernel_sizes");
        require(separate != layer.contains("kernel_size"));
        if (separate) require(layer.at("kernel_sizes").is_array() && layer.at("kernel_sizes").size() == ds.size());
        for (size_t i=0; i<ds.size(); ++i) {
            const int k = dim(separate ? layer.at("kernel_sizes").at(i) : layer.at("kernel_size"));
            const int lookback = (k - 1) * dim(ds.at(i),8192);
            history += lookback;
            budget.charge(2LL * c * lookback + 64LL * (6*c + 10*b + 4*skip + 1));
            bool gate = false;
            if (layer.contains("gating_mode")) {
                const auto& modes = layer.at("gating_mode");
                if (modes.is_array()) require(modes.size() == ds.size());
                const auto& mode = modes.is_array() ? modes.at(i) : modes;
                require(mode == "none" || mode == "gated" || mode == "blended");
                gate = mode != "none";
            } else if (layer.contains("gated")) gate = flag(layer.at("gated"));
            for (auto key : {"activation","secondary_activation"}) {
                if (key[0] == 's' && (!gate || !layer.contains(key))) continue;
                const auto& acts = layer.at(key);
                if (acts.is_array()) require(acts.size() == ds.size());
                const auto& a = acts.is_array() ? acts.at(i) : acts;
                require(a.is_string() || (a.is_object() && a.at("type").is_string() && !a.contains("negative_slopes")));
            }
            expected += (gate ? 2 : 1) * b * (c * k + 2); // conv, bias, mono condition
            if (residual) expected += c * (b + 1);
            if (project) expected += skip * (b + 1);
        }
        if (!unset(layer,"head")) {
            const auto& head = layer.at("head");
            int k = dim(head.at("kernel_size"));
            previousHead = dim(head.at("out_channels"));
            const int lookback = (k-1) * (head.contains("head_dilation") ? dim(head.at("head_dilation"),8192) : 1);
            history += lookback;
            budget.charge(2LL * skip * lookback);
            expected += previousHead * (skip * k + flag(head.at("bias")));
        } else {
            previousHead = dim(layer.at("head_size"));
            expected += previousHead * (skip + flag(layer.at("head_bias")));
        }
        budget.charge(64LL * (8*c + 4*skip + 4*previousHead));
        require(history <= 65536);
    }
    require(previousHead == 1);
    return expected;
}

void check(const Json& model, int rate, Budget& budget, int depth=0) {
    const auto& arch = model.at("architecture");
    const auto& cfg = model.at("config");
    const auto& w = model.at("weights");
    require(depth <= 2 && arch.is_string() && cfg.is_object() && w.is_array());
    require(model.at("version").is_string() && model.at("version").get_ref<const std::string&>().size() <= 24);
    require(!model.contains("sample_rate") || model.at("sample_rate") == rate);
    for (auto key : {"in_channels","out_channels"})
        require(!cfg.contains(key) || dim(cfg.at(key)) == 1);
    size_t expected = 0;
    if (arch == "SlimmableContainer") {
        const auto& entries = cfg.at("submodels");
        require(depth == 0 && entries.is_array() && !entries.empty() && entries.size() <= 8);
        double last = 0;
        for (const auto& entry : entries) {
            const auto& value = entry.at("max_value");
            require(value.is_number() && value > last && value <= 1);
            last = value.get<double>();
            check(entry.at("model"), rate, budget, depth+1);
        }
        require(last == 1);
    } else if (arch == "Sequential") {
        const auto& models = cfg.at("models");
        require(models.is_array() && !models.empty() && models.size() <= 4);
        for (const auto& sub : models) check(sub,rate,budget,depth+1);
    } else if (arch == "WaveNet") {
        expected = waveWeights(cfg, budget);
    } else if (arch == "LSTM") {
        require(dim(cfg.at("input_size")) == 1);
        int h = dim(cfg.at("hidden_size")), n = dim(cfg.at("num_layers"),4);
        expected = h + 1;
        for (int i=0;i<n;i++) expected += 4*h*((i ? h : 1)+h) + 6*h;
    } else if (arch == "Linear") {
        expected = dim(cfg.at("receptive_field"),65536) + flag(cfg.at("bias"));
        budget.charge(24 * expected);
    } else throw std::runtime_error("Arquitetura NAM sem suporte local");
    require(expected == w.size());
    budget.charge(expected);
    for (const auto& value : w) require(value.is_number() && std::isfinite(value.get<float>()));
}

std::unique_ptr<nam::DSP> load(const std::string& path, int rate) {
    std::ifstream file(path, std::ios::binary|std::ios::ate);
    require(file && file.tellg()>0 && file.tellg()<=8*1024*1024);
    file.seekg(0);
    try {
        int events = 0;
        auto cfg = Json::parse(file, [&](int depth, Json::parse_event_t, Json&) {
            require(depth<=64 && ++events<=400000);
            return true;
        });
        require(cfg.contains("sample_rate") || rate==48000);
        Budget budget;
        check(cfg,rate,budget);
        auto dsp = nam::get_dsp(cfg);
        require(dsp && dsp->NumInputChannels()==1 && dsp->NumOutputChannels()==1);
        if (cfg.at("architecture")=="SlimmableContainer") {
            auto* slim = dynamic_cast<nam::SlimmableModel*>(dsp.get());
            require(slim!=nullptr);
            slim->SetSlimmableSize(1.0);
        }
        return dsp;
    } catch (const Json::exception&) {
        throw std::runtime_error("Estrutura do arquivo NAM inválida");
    }
}
} // namespace

void render(const std::string& path, const float* input, float* output, int count,
            int rate, const std::function<void(int)>& progress) {
    require(input && output && count>0 && (rate==44100 || rate==48000));
    if (progress) progress(0);
    auto dsp = load(path,rate);
    constexpr int block = 64;
    dsp->Reset(rate,block);
    NAM_SAMPLE in[block], out[block];
    NAM_SAMPLE* inputs[] = {in};
    NAM_SAMPLE* outputs[] = {out};
    int done = 0;
    while (done<count) {
        const int n = std::min(block,count-done);
        std::copy_n(input+done,n,in);
        std::fill(in+n,in+block,0);
        dsp->process(inputs,outputs,n);
        for (int i=0; i<n; ++i) {
            const float sample = static_cast<float>(out[i]);
            require(std::isfinite(sample));
            output[done+i]=sample;
        }
        done+=n;
        if (progress && (done==count || done%16384==0))
            progress(static_cast<int>(100LL*done/count));
    }
}
} // namespace nf
