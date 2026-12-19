# Pashto Live for iOS 16+

Experimental iPhone and iPad app. Install Xcode, CocoaPods and XcodeGen on a Mac. Run `bash ios/setup.sh`, open ios/PashtoLive.xcworkspace and choose your Apple development team and a unique bundle ID. Select your connected device and press Run. The unsigned Actions artifact cannot be installed directly.

Use Wi-Fi for the initial downloads and leave about 3 GB free. Download the speech model in the app or import [ggml-large-v3-q5_0.bin](https://huggingface.co/ggerganov/whisper/blob/main/ggml-large-v3-q5_0.bin) from Files. Select Urdu or Both and tap Prepare offline Urdu to initialize the language pack. Allow microphone access and speak in short phrases. Backgrounding stops capture. Captions are kept in memory.

Whisper.cpp translates Pashto speech to English on device. Google ML Kit translates English to Urdu. Long delays and serious errors are possible, including incorrect numbers and invented details. Do not use for medical decisions or emergencies. The app has not been device tested.
