# Pashto Live

## iPhone and iPad

[SwiftUI source and setup](ios/README.md) · [Unsigned iOS builds](https://github.com/yousaf465/PashtoLive/actions/workflows/ios.yml)

Requires iOS 16+ and Apple signing to install. Experimental translation can produce serious errors.

## Android 0.1.1

Experimental offline Pashto speech translation for Android 8+ on ARM64. [Download the signed APK](https://github.com/yousaf465/PashtoLive/releases/download/v0.1.1/PashtoLive-0.1.1.apk) and install it on your phone. On first launch, download the 1.78 GB Whisper Large v3 model over Wi-Fi. For Urdu, also download the ML Kit language pack. Choose English, Urdu or both and allow microphone access. Speak in short phrases and pause between them.

**Accuracy warning** — Recorded Pashto tests produced incorrect facts, numbers and repetitive text. Captions may lag substantially or fail on phones with limited memory. Urdu translation uses the English result and can compound errors. Do not rely on this prototype for medical, emergency or other consequential conversations. The signed APK has not been tested on a physical phone.

## Recover the signed APK from source

The package directory contains a split ZIP. From the repository root on Linux run

    cat package/zip.part?? > app.zip
    unzip -o app.zip
    sha256sum -c SHA256SUMS

On Windows PowerShell run

    cmd /c "copy /b package\zip.part* app.zip"
    Expand-Archive app.zip -DestinationPath . -Force
    Get-FileHash .\PashtoLive-0.1.1.apk

Compare the result with SHA256SUMS before installing.

## Build

Use JDK 17, Gradle 8.9, Android SDK 35 and Build Tools 35.0.0. From this directory run the following commands on Linux.

    curl -fL https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-2.0.4.aar -o speech.aar
    echo '1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc  speech.aar' | sha256sum -c -
    gradle assembleDebug

Release builds require separate signing. Private signing files are excluded.

## Dependencies

The app uses sherpa-onnx, ONNX Runtime, OpenAI Whisper and Google ML Kit Translation. Source model files come from https://huggingface.co/csukuangfj/sherpa-onnx-whisper-large-v3 and are checked against SHA-256 hashes. See src/main/assets/licenses.txt for included notices.
