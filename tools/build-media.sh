#!/usr/bin/env bash
# Build the standalone media processor. Run from a Linux x86_64 host.
set -euo pipefail
export LC_ALL=C SOURCE_DATE_EPOCH=1780185600
src=$(cd "$(dirname "$0")/.." && pwd)
base=$(realpath -m "${YTMD_WORK:-$src/build}")
target=$1
case "$target" in windows|arm64-v8a|armeabi-v7a|x86_64|linux) ;; *) exit 2 ;; esac
prefix="$base/media/$target"
dir="$base/tmp/media-$target"
mkdir -p "$prefix" "$dir"
cd "$src/vendor"
echo '8155bdaf6640bfcec206d543a152832d1737a225eb64edf7d9e4f912f0f04bac  ffmpeg-8.1.4.tar.xz
ddfe36cab873794038ae2c1210557ad34857a4b6bdc515785d1da9e175b1da1e  lame-3.100.tar.gz' | sha256sum -c -
cd "$dir"
if [[ ! -f ffmpeg-8.1.4/configure ]]; then tar xJf "$src/vendor/ffmpeg-8.1.4.tar.xz"; fi
if [[ ! -f lame-3.100/configure ]]; then tar xzf "$src/vendor/lame-3.100.tar.gz"; fi
jobs=${JOBS:-3}
ccopt=(-O2 -fno-ident)
ldopt=()
args=()
out=ffmpeg
case "$target" in
 windows)
    host=x86_64-w64-mingw32
    CC=$host-gcc
    AR=$host-ar; RANLIB=$host-ranlib; NM=$host-nm; STRIP=$host-strip
    args+=(--target-os=mingw32 --arch=x86_64 --enable-cross-compile --cross-prefix=$host- --disable-pthreads --enable-w32threads)
    ldopt+=(-static -Wl,--no-insert-timestamp)
    out=ffmpeg.exe
    ;;
 linux)
    host=x86_64-linux-gnu; CC=gcc; AR=ar; RANLIB=ranlib; NM=nm; STRIP=strip
    ;;
 *)
    bin="$ANDROID_NDK_ROOT/toolchains/llvm/prebuilt/linux-x86_64/bin"
    export PATH="$bin:$PATH"
    case "$target" in
      arm64-v8a)    arch=aarch64; triple=aarch64-linux-android; host=aarch64-linux-gnu ;;
      armeabi-v7a)  arch=arm; triple=armv7a-linux-androideabi; host=arm-linux-gnueabi ;;
      x86_64)       arch=x86_64; triple=x86_64-linux-android; host=x86_64-linux-android ;;
    esac
    CC=${triple}29-clang; AR=llvm-ar; RANLIB=llvm-ranlib; NM=llvm-nm; STRIP=llvm-strip
    args+=(--arch=$arch --target-os=android --enable-cross-compile --enable-pic --enable-pthreads --disable-asm --pkg-config=false --cxx=${CC}++ --as=$CC --ld=$CC)
    ccopt+=(-fPIC -Wno-error=implicit-function-declaration -Wno-error=incompatible-function-pointer-types)
    ldopt+=(-Wl,-z,max-page-size=16384)
    ;;
esac
export CC AR RANLIB NM STRIP
cd "$dir/lame-3.100"
if [[ ! -f "$prefix/lib/libmp3lame.a" ]];then
    CFLAGS="-ffile-prefix-map=$dir=/src ${ccopt[*]}" LDFLAGS="${ldopt[*]}" ./configure --prefix="$prefix" --host="$host" --build=x86_64-pc-linux-gnu --enable-static --disable-shared --disable-decoder --disable-frontend --disable-gtktest --disable-nasm --with-pic
    make -j"$jobs" -C libmp3lame
    make -C include install
    make -C libmp3lame install
fi
cd "$dir/ffmpeg-8.1.4"
if [[ ! -f ffbuild/config.mak ]];then
# FFmpeg records its configure arguments in the executable.
CFLAGS="-ffile-prefix-map=$dir=/src" ./configure --prefix=/opt/ytmd "${args[@]}" --cc="$CC" --ar="$AR" --nm="$NM" --ranlib="$RANLIB" --strip="$STRIP" \
 --extra-cflags="-I../../../media/$target/include ${ccopt[*]}" --extra-ldflags="-L../../../media/$target/lib ${ldopt[*]}" \
 --disable-autodetect --disable-debug --disable-doc --disable-network --disable-shared --enable-static \
 --disable-everything --disable-avdevice --disable-ffprobe --disable-ffplay --enable-ffmpeg \
 --disable-gpl --disable-nonfree --enable-libmp3lame --enable-small --enable-protocol=file,pipe,fd \
 --enable-demuxer=mov,matroska,mp3,flac,ogg,wav,aac,mpegts,flv,image2,image2pipe,mjpeg,jpeg_pipe,png_pipe,webp_pipe \
 --enable-muxer=mp4,ipod,mp3,image2,image2pipe,null,mov,adts,webm,mpegts,matroska \
 --enable-encoder=aac,libmp3lame,mjpeg,pcm_s16le,wrapped_avframe \
 --enable-decoder=aac,aac_latm,mp3,mp3float,opus,vorbis,flac,pcm_s16le,mjpeg,png,webp,vp9,h264,hevc,vp8,mpeg4,av1 \
 --enable-filter=scale,format,aformat,aresample,anull,null,trim,atrim,transpose,vflip,hflip,rotate,copy,acopy,setpts,asetpts,amix,pan \
 --enable-parser=aac,aac_latm,av1,h264,hevc,vp9,vp8,mjpeg,mpegaudio,flac,opus,vorbis,webp \
 --enable-bsf=aac_adtstoasc,extract_extradata,h264_mp4toannexb,hevc_mp4toannexb,vp9_superframe,av1_metadata
fi
make -j"$jobs" "$out"
mkdir -p "$prefix/bin"
cp "$out" "$prefix/bin"
grep -E 'FFMPEG_CONFIGURATION|FFMPEG_LICENSE' config.h > "$prefix/configuration.txt"
grep -q 'LGPL version 2.1 or later' "$prefix/configuration.txt"
sha256sum "$prefix/bin/$out"
