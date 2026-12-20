# Building YTMD 5.0

Build from the repository root on Linux x86_64. The main entry point is `build.py`. The two front ends share the queue, metadata and media modules in `app/`. The Windows host uses WebView2. Android uses native views and a foreground service.

## Requirements

- Python 3.11 or newer, Bash, curl, unzip, GNU make, GCC, G++, Perl, NASM, tar and xz.
- For Windows, use a POSIX MinGW-w64 x86_64 toolchain with gcc, g++, windres and objdump, NSIS 3 with English and Russian language resources and 7-Zip.
- For Android, use JDK 21 and Android NDK r28c. Set `ANDROID_NDK_ROOT` to the unpacked NDK directory. Review the Android SDK and Microsoft WebView2 terms before using those tools.

The build fetches missing files listed in [dependencies.json](dependencies.json), including the official yt-dlp zip, and checks their SHA-256 digests. For an offline build, stage those files by their manifest names in `$YTMD_WORK/cache`. The archives in [vendor](vendor/) have their own checksum list.

```bash
export YTMD_WORK="$PWD/build"
(cd vendor && sha256sum -c SHA256SUMS)
python3 -B build.py windows
export ANDROID_NDK_ROOT="/absolute/path/to/android-ndk-r28c"
python3 -B build.py android
```

Run only the target you need. Use a fresh build directory after changing the toolchain or FFmpeg options. Keep the work and NDK paths free of spaces. The Windows target produces the installer and an intermediate ZIP under `$YTMD_WORK/dist`. The Android target produces one universal APK. Set both `YTMD_KEYSTORE` and `YTMD_KEYPASS` in the build environment for an existing single-key PKCS12 keystore. With neither variable set the build uses a local development certificate. Keep credentials outside the repository.

## FFmpeg and LAME

YTMD runs FFmpeg 8.1.4 as a separate process. The executable contains LAME 3.100. See [NOTICE.txt](NOTICE.txt), [licences](licenses/) and the [build recipe](tools/build-media.sh). The recipe disables network support and GPL and nonfree components in FFmpeg. The Android package uses a separate Python runtime and QuickJS from the pinned AAR.

To rebuild the media processor, select a target below. The package builds invoke these commands automatically on a clean build.

```bash
bash tools/build-media.sh windows
bash tools/build-media.sh arm64-v8a
bash tools/build-media.sh armeabi-v7a
bash tools/build-media.sh x86_64
```

For a modified media processor, extract the original FFmpeg and LAME archives into a clean `$YTMD_WORK/tmp/media-TARGET` directory and edit the extracted sources before running that target. Keep the originals in `vendor/` for the archive digest checks. The build reuses the extracted directories and links LAME into the new executable. Use the resulting `ffmpeg.exe` in `runtime/` on Windows. On Android rebuild and sign the APK to replace each ABI's `libffmpeg.so`.

## Interface assets

The atlas, icon sizes and font are checked in. To rebuild the artwork from `art/`, install ImageMagick 7 and Node.js and run `node tools/slice.cjs`. The slicer also processes both language flags.

## Tests

Run the following checks after building both targets. Set up Python Playwright and its Chromium browser, or set `CHROMIUM` to a compatible executable. Linux media tests use FFmpeg on the host. A local build is available with `bash tools/build-media.sh linux`.

```bash
export PATH="$YTMD_WORK/media/linux/bin:$PATH"
export PYTHONPATH="$PWD/app:$YTMD_WORK/cache/yt-dlp.zip:$PWD/vendor/mut.whl:$PWD/vendor/cert.whl"
python3 -B tests/checks.py
python3 -B tests/interface.py
python3 -B tests/layout.py
python3 -B tests/audit.py
python3 -B tests/native_audit.py
python3 -B tests/installer.py
python3 -B tests/windows_smoke.py "$YTMD_WORK/tmp/windows-payload/YTMD/runtime"
python3 -B tests/stress.py "$YTMD_WORK/tmp/windows-payload/YTMD/runtime" --count 610
python3 -B tools/inventory.py
```

The stress test serves local audio and JPEG samples and reopens the queue after pausing. The inventory is written to `$YTMD_WORK/dist/inventory.json`. To test the installed Windows runtime, run `tools\check_windows.cmd "%LOCALAPPDATA%\Programs\YTMD"` from the source directory.

Android instrumentation modifies preferences, simulates acceptance and creates temporary files. Use a disposable emulator with adb and the same signing key for both packages. Run the UI suite first.

```bash
python3 -B tests/android/build_test.py
adb install --no-streaming -r "$YTMD_WORK/dist/YTMD-5.0-Android.apk"
adb install --no-streaming -r -t "$YTMD_WORK/tmp/storage-test/verify.apk"
for suite in ui channel engine notifications storage
do
  adb shell am instrument -w -e suite "$suite" app.ytmd.ru.tests/app.ytmd.ru.Check
done
```

