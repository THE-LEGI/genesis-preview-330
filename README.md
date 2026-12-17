> Hello, I made this project because I'm curious. I don't like limitations of the human life and governments nor do I fight for any side. Have fun using it and have a wonderful day. :)

# GENESIS 36.0.0 — Android app (package org.genesis.preview)

## Current version: 36.0.0
Update 35 adds picture understanding: llama.cpp's multimodal library (mtmd) is built into `libgenesis_native` (`app/src/main/cpp/native_vision.cpp`), vision packs are pinned in `ImageCatalog.java` ("Eyes"), rules live in `VisionPolicy.java`, page pictures in `native_pictures.py`. Host tests: `host-tests/Update35Test.java`, `host-tests/update35_test.py`. Cloud builds reuse compiled engine files through ccache.

Update 32 makes speech natural for every selected voice: `SpeechText.java` prepares answers for speaking (no markup, English numbers and units as words, owner pronunciations) and plans pauses, breaths and a gentle tempo by mood; `VoiceController` queues all sentences at once with exact silences. Host tests: `host-tests/SpeechTextTest.java`.

Update 31 adds the tabbed interface, separate conversations, the Create studio (pictures, documents, games, videos, own tools) and learning from answer ratings. Picture engine: stable-diffusion.cpp (`25168e5e7ed004ebe3de90a877b0b1bd98217a91`) as `libgenesis_image` (JNI in `app/src/main/cpp/image_engine.cpp`; `sd_android_compat.h` removes process spawning). Picture models are pinned in `ImageCatalog.java`.

See RELEASE_NOTES.md. Build with `bash scripts/build-apk.sh` (JDK 17, Android SDK 35, NDK 27.2.12479018, CMake 3.22.1, Python 3.11). It produces a debuggable test APK (x86_64, for the emulator only) for the emulator gates and the owner release (not debuggable, arm64 only), which CI signs with the owner's key and publishes as `GENESIS_<version>_debug.apk` on main only after all tests and emulator checks pass. Native engine: llama.cpp b13000 (`8b8de44c287ae2390adbb7a6d7e251f514602c43`). Host tests: `host-tests/` (see `.github/workflows/android-build.yml` for the exact commands). Signed source packages: `scripts/sign-gupdate.sh` / workflow "signed-gupdate". Recommended models are pinned in `ModelCatalog.java`.

Update 36 adds the page gallery: after a link was read, `native_pictures.py` lists every picture of that page (`gallery_links`), the chat shows them numbered (`MainActivity.fetchGallery`), and a number fetches that picture in the largest version the page offers (`gallery_picture`, chosen by real pixel size) and saves it unchanged to Pictures/GENESIS (`PictureSaver.java`). Rules: `PagePictures.java`; tests: `host-tests/Update36Test.java`, `host-tests/update36_test.py`.
