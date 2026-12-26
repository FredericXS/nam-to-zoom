#!/usr/bin/env bash
# Link the generated object files directly so the NAM registrars survive.
set -euo pipefail
compiler=${1:?Usage: teacher_build.sh CXX OUT_DIR [CORE_DIR]}
mkdir -p "${2:?Missing output directory}"
out=$(realpath "$2")
core=${3:-"$out/core"}
src=$(cd "$(dirname "$0")" && pwd)
bash "$src/get_core.sh" "$core"
core=$(realpath "$core")
flags=(-std=c++20 -O2 -DNDEBUG -fPIC -fvisibility=hidden -ffunction-sections -fdata-sections
       -DNAM_ENABLE_A2_FAST -DNOMINMAX -DEIGEN_MPL2_ONLY -I"$core"
       -isystem "$core/Dependencies/eigen" -isystem "$core/Dependencies/nlohmann")
{
    printf 'NeuralAmpModelerCore\nhttps://github.com/sdatkinson/NeuralAmpModelerCore/tree/%s\n' "$(git -C "$core" rev-parse HEAD)"
    cat "$core/LICENSE"
    printf '\nnlohmann/json (MIT)\nCopyright 2013 - 2025 Niels Lohmann <https://nlohmann.me>\n'
    sed -n '/^Permission is hereby granted/,$p' "$core/LICENSE"
    printf '\nEigen, unmodified source available at\nhttps://gitlab.com/libeigen/eigen/-/tree/%s\n' "$(git -C "$core/Dependencies/eigen" rev-parse HEAD)"
    cat "$core"/Dependencies/eigen/COPYING.{MPL2,BSD,APACHE,MINPACK}
} > "$out/NOTICE.txt"
fingerprint=$(printf '%s\n' "$compiler" "$("$compiler" --version)" "${flags[@]}" "$core" | sha256sum)
if [[ -f "$out/teacher-compiler" && $(cat "$out/teacher-compiler") != "$fingerprint" ]]; then
    echo 'Use a separate object directory for each compiler or target.' >&2
    exit 1
fi
printf '%s\n' "$fingerprint" > "$out/teacher-compiler"
pending=
for file in "$core"/NAM/{*.cpp,wavenet/*.cpp} "$src/teacher.cpp"; do
    name=$(basename "$file" .cpp)
    obj="$out/nf_$name.o"
    if [[ -f "$obj" && "$obj" -nt "$file" && "$obj" -nt "$src/teacher_build.sh" &&
          ( "$name" != teacher || "$obj" -nt "$src/teacher.h" ) ]]; then
        continue
    fi
    ( "$compiler" "${flags[@]}" -c "$file" -o "$obj.tmp" && mv "$obj.tmp" "$obj" ) &
    pid=$!
    if [[ -n "$pending" ]]; then wait "$pending"; fi
    pending=$pid
done
if [[ -n "$pending" ]]; then wait "$pending"; fi
