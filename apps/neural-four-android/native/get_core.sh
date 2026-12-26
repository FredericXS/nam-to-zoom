#!/usr/bin/env bash
# Use exactly the NAM Core tree from the nam2zoom desktop renderer.
set -euo pipefail
core=${1:?Usage: get_core.sh CORE_DIR}
revision=0b3d3c97b0859a3a8c92a8628c4dd89a25eb5842
eigen=bc3b39870ecb690a623a3f49149a358b95c5781d
if [[ ! -d "$core" ]]; then
    git init -q "$core"
    git -C "$core" fetch --depth=1 https://github.com/sdatkinson/NeuralAmpModelerCore.git "$revision"
    git -C "$core" checkout -q --detach "$revision"
fi
test "$(git -C "$core" rev-parse HEAD)" = "$revision" || { echo "Different NAM Core revision" >&2; exit 1; }
if [[ ! -f "$core/Dependencies/eigen/Eigen/Core" ]]; then
    git -C "$core" submodule update --init --depth 1 Dependencies/eigen
fi
test "$(git -C "$core/Dependencies/eigen" rev-parse HEAD)" = "$eigen"
git -C "$core" diff --quiet HEAD -- NAM Dependencies/nlohmann
git -C "$core/Dependencies/eigen" diff --quiet HEAD -- Eigen
