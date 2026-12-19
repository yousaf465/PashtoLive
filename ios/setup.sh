#!/bin/bash
set -eu
cd "$(dirname "$0")"
curl -fLsS --retry 3 https://github.com/ggml-org/whisper.cpp/releases/download/v1.7.6/whisper-v1.7.6-xcframework.zip -o whisper.zip
echo "9fcb28106d0b94a525e59bec057e35b57033195ac7408d7e1ab8e4b597cdfeb5  whisper.zip" | shasum -a 256 -c -
unzip -oq whisper.zip
xcodegen generate
pod install --repo-update
