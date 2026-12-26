#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
out=$(realpath -m "${1:?absolute output directory}")
mode=${2:-android}
mkdir -p "$out"
objects=${NF_OBJECTS:-"$out/obj"}
flags=(-O3 -fPIC -fvisibility=hidden -ffunction-sections -fdata-sections -ffp-contract=fast -std=c++20 -pthread)
link=(-shared -Wl,--gc-sections,-z,defs,-z,relro,-z,now)
if [[ "$mode" == host ]]; then
    CXX=g++
    java=$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")
    flags+=(-I"$java/include" -I"$java/include/linux" -march=native)
else
    CXX="${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to NDK r27c}/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang++"
    link+=(-static-libstdc++ -Wl,-z,max-page-size=16384,--exclude-libs,ALL -s)
fi
bash teacher_build.sh "$CXX" "$objects" "${NAM_CORE:-$objects/core}"
dsp=../../../dsp/nam_a2_compact
"$CXX" "${flags[@]}" -I"$dsp" -x c++ convert.cpp train.cpp "$dsp/compact_pair.c" "$dsp/drive_pair.c" -x none \
    "$objects"/nf_*.o "${link[@]}" -o "$out/libneuralfour.so"
cat ../../../LICENSE "$objects/NOTICE.txt" > "$out/NOTICE.txt"
