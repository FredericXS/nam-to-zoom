#!/usr/bin/env bash
# JVM + host JNI. A fresh private directory is required. The test exports a private .nam there.
set -euo pipefail
cd "$(dirname "$0")/.."
out=${1:?absolute path to fresh output directory}
mkdir "$out"
bash native/build_native.sh "$out" host
javac -encoding UTF-8 -cp "${ANDROID_JSON:?path to android-json.jar}" -d "$out" \
  src/{Four,Cab,Nam,ImportNam,Converter,Library}.java tests/WorkspaceTest.java
java -Xcheck:jni -Djava.library.path="$out" -cp "$out:$ANDROID_JSON" \
  io.github.fredericxs.neuralfour.WorkspaceTest "$out" "$2" "${3:-original}" "${4:-FAST}"
