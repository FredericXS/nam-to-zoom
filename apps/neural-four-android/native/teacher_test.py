"""Standalone host tests for the JNI teacher. No USB or personal captures needed.

Run teacher_build.sh with a native host compiler before this test:
    python3 teacher_test.py HOST_OBJ_DIR CORE_DIR
"""
from pathlib import Path
from tempfile import TemporaryDirectory
import json
import os
import subprocess
import sys

HERE = Path(__file__).resolve().parent
OBJECTS, CORE = map(Path, sys.argv[1:])
EXAMPLES = CORE / "example_models"
HARNESS = r"""
#include "teacher.h"
#include <cmath>
#include <iostream>
#include <stdexcept>
#include <vector>
int main(int argc, char** args) {
    constexpr int n = 33017; // two progress intervals, final partial block
    std::vector<float> input(n), output(n);
    for(int i=0;i<n;i++) input[i] = ((i % 31)-15)/64.f;
    const std::string mode(args[2]);
    int previous = -1;
    try {
        nf::render(args[1],input.data(),output.data(),n,48000,[&](int percent){
            if (previous>percent || percent<0 || percent>100) throw std::logic_error("progress");
            previous = percent;
            if(mode=="cancel" && percent>0 && percent<100) throw std::runtime_error("cancel");
        });
        if(previous != 100 || mode=="cancel" || mode=="reject") return 2;
        for(int i=0;i<n;i++){
            if(!std::isfinite(output[i])) return 3;
            if(mode=="half" && std::abs(output[i]-0.5f*input[i])>1.e-6f) return 4;
        }
    } catch(const std::runtime_error& e){
        if(mode=="cancel" && std::string(e.what())=="cancel") return 0;
        if(mode=="reject" && previous==0) return 0;
        std::cerr<<e.what()<<std::endl;
        return 1;
    }
    return 0;
}
"""

with TemporaryDirectory() as tmp:
    root = Path(tmp)
    src = root / "probe.cpp"
    src.write_text(HARNESS)
    exe = root / "probe"
    subprocess.run([os.environ.get("CXX","g++"), "-std=c++20", "-I", HERE, src,
                    *sorted(OBJECTS.glob("nf_*.o")), "-o", exe], check=True)

    def run(model, mode):
        if isinstance(model, Path):
            src = model
        else:
            src = root / "probe.nam"
            src.write_text(json.dumps(model))
        subprocess.run([exe,src,mode], check=True, timeout=20)

    def linear(gain):
        return {"version":"0.7.0","architecture":"Linear","sample_rate":48000,
                "config":{"receptive_field":1,"bias":False},"weights":[gain]}

    run(linear(0.5), "half")
    run(linear(0.5), "cancel")
    run(dict(linear(1), architecture="Sequential", weights=[],
             config={"models":[linear(0.25),linear(2.0)]}), "half")
    run(dict(linear(1), architecture="SlimmableContainer", weights=[],
             config={"submodels":[{"max_value":0.5,"model":linear(0.25)},
                                  {"max_value":1,"model":linear(0.5)}]}), "half")
    for filename in ["A2.nam","wavenet.nam","wavenet_a1_standard.nam","lstm.nam"]:
        path = EXAMPLES / filename
        run(path,"ok")
        short = json.loads(path.read_text())
        target = short if short["weights"] else short["config"]["submodels"][-1]["model"]
        target["weights"].pop()
        run(short,"reject")
    run(dict(linear(1),sample_rate=44100),"reject")
    run(dict(linear(1),weights=[1e100]),"reject")
    deep = []
    for _ in range(80):
        deep = [deep]
    run(dict(linear(1),metadata=deep),"reject")
    run(dict(linear(1),config={"receptive_field":-1,"bias":False}),"reject")
    for key, value in [("groups_input",0), ("channels",1e18), ("dilations",[1,0]),
                       ("kernel_size",0), ("condition_size",2)]:
        model = json.loads((EXAMPLES/"wavenet.nam").read_text())
        model["config"]["layers"][0][key] = value
        run(model,"reject")
    # Valid stream length but over 12 MiB for the input history alone.
    wide = {"input_size":1, "condition_size":1, "head_size":1, "channels":64,
            "kernel_size":5, "dilations":[8192], "activation":"Tanh",
            "gated":False, "head_bias":True}
    run(dict(linear(1),architecture="WaveNet",
             config={"layers":[wide], "head":None, "head_scale":0.01},
             weights=[0.]*(64 + 64*(5*64+2) + 64*65 + 65 + 1)),"reject")
    print("NAM teacher: Core examples, submodel selection, mono, cancellation and guards passed")
