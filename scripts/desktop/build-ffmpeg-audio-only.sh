#!/usr/bin/env bash
# Reproducible Windows x64 LGPLv3 audio-only FFmpeg 8.1 shared DLL build for Riff Desktop.
# Matches Riff's pinned upstream FFmpeg revision (native/riff-audio/README.md) while stripping
# video/subtitle/image codecs, hardware video accel, and unused network protocols (~110 MiB -> ~8-12 MiB).
#
# Run on Ubuntu/Debian (GitHub Actions ubuntu-latest or WSL):
#   sudo apt-get update && sudo apt-get install -y gcc-mingw-w64-x86-64 g++-mingw-w64-x86-64 nasm make pkg-config git zip
#   bash scripts/desktop/build-ffmpeg-audio-only.sh
#
# Output:
#   dist/ffmpeg-riff-audio-win64-lgpl-shared.zip (+ .sha256 + corresponding-source tarball)
set -euo pipefail

FFMPEG_COMMIT="${FFMPEG_COMMIT:-760d10603ecd7ea1e47a5787b2c7d47d5bc257f2}"
FFMPEG_REPO="${FFMPEG_REPO:-https://github.com/FFmpeg/FFmpeg.git}"
WORK_DIR="${WORK_DIR:-$(pwd)/build/ffmpeg-audio-only}"
OUT_DIR="${OUT_DIR:-$(pwd)/dist}"
PREFIX="$WORK_DIR/install"
SRC_DIR="$WORK_DIR/ffmpeg-src"

mkdir -p "$WORK_DIR" "$PREFIX" "$OUT_DIR"

if [ ! -d "$SRC_DIR/.git" ]; then
    git clone --no-checkout "$FFMPEG_REPO" "$SRC_DIR"
fi
git -C "$SRC_DIR" fetch --depth 1 origin "$FFMPEG_COMMIT"
git -C "$SRC_DIR" checkout --force "$FFMPEG_COMMIT"

# Archive corresponding source for LGPLv3 compliance.
git -C "$SRC_DIR" archive --format=tar.gz --prefix="ffmpeg-$FFMPEG_COMMIT/" -o "$OUT_DIR/ffmpeg-$FFMPEG_COMMIT-source.tar.gz" "$FFMPEG_COMMIT"

cd "$SRC_DIR"
make distclean >/dev/null 2>&1 || true

# All-audio, zero-video configuration:
# - Keeps every built-in audio decoder, audio parser, and common audio container demuxer (including local formats
#   like FLAC, MP3, AAC, Opus, Vorbis, ALAC, WAV/PCM, AIFF, WavPack, APE, Musepack, WMA, DSD/DSF, Ogg, Matroska/WebM, MP4/M4A).
# - Keeps ipod/mp4 muxer + built-in AAC-LC encoder for Riff's tagged M4A export (NativeAudio.exportAac / exportConvertAac).
# - Keeps libswresample + avutil + avcodec + avformat; omits avdevice, avfilter, swscale, programs, docs, network, hwaccel.
./configure \
    --prefix="$PREFIX" \
    --arch=x86_64 \
    --target-os=mingw32 \
    --cross-prefix=x86_64-w64-mingw32- \
    --enable-cross-compile \
    --enable-shared \
    --disable-static \
    --enable-version3 \
    --disable-gpl \
    --disable-nonfree \
    --disable-debug \
    --disable-doc \
    --disable-programs \
    --disable-avdevice \
    --disable-swscale \
    --disable-avfilter \
    --disable-network \
    --disable-autodetect \
    --disable-everything \
    --enable-protocol=file \
    --enable-demuxer=aac,ac3,aiff,ape,asf,au,caf,dsf,flac,m4v,matroska,mov,mp3,mpc,mpc8,ogg,pcm_alaw,pcm_f32be,pcm_f32le,pcm_f64be,pcm_f64le,pcm_mulaw,pcm_s16be,pcm_s16le,pcm_s24be,pcm_s24le,pcm_s32be,pcm_s32le,pcm_u8,tak,tta,wav,wv \
    --enable-muxer=ipod,mp4 \
    --enable-parser=aac,aac_latm,ac3,flac,mpegaudio,opus,vorbis,tak \
    --enable-decoder=aac,aac_fixed,aac_latm,ac3,alac,ape,dsd_lsbf,dsd_lsbf_planar,dsd_msbf,dsd_msbf_planar,eac3,flac,mp1,mp1float,mp2,mp2float,mp3,mp3adu,mp3adufloat,mp3float,mp3on4,mp3on4float,mpc7,mpc8,opus,pcm_alaw,pcm_bluray,pcm_dvd,pcm_f16le,pcm_f24le,pcm_f32be,pcm_f32le,pcm_f64be,pcm_f64le,pcm_lxf,pcm_mulaw,pcm_s8,pcm_s8_planar,pcm_s16be,pcm_s16be_planar,pcm_s16le,pcm_s16le_planar,pcm_s24be,pcm_s24daud,pcm_s24le,pcm_s24le_planar,pcm_s32be,pcm_s32le,pcm_s32le_planar,pcm_u8,pcm_u16be,pcm_u16le,pcm_u24be,pcm_u24le,pcm_u32be,pcm_u32le,tak,tta,vorbis,wavpack,wmalossless,wmapro,wmav1,wmav2,wmavoice \
    --enable-encoder=aac \
    --enable-bsf=aac_adtstoasc \
    --enable-swresample \
    --extra-ldflags="-static-libgcc"

make -j"$(nproc)"
make install

# Strip symbols and package ABI-compatible DLLs + headers + import libs + LGPLv3 license.
x86_64-w64-mingw32-strip --strip-unneeded "$PREFIX"/bin/*.dll
cp -f "$PREFIX"/bin/*.lib "$PREFIX/lib/" 2>/dev/null || true
cp -f "$SRC_DIR/COPYING.LGPLv3" "$PREFIX/LICENSE.txt"

ZIP_PATH="$OUT_DIR/ffmpeg-riff-audio-win64-lgpl-shared.zip"
rm -f "$ZIP_PATH"
(cd "$PREFIX" && zip -r -9 "$ZIP_PATH" bin include lib LICENSE.txt)
sha256sum "$ZIP_PATH" > "$ZIP_PATH.sha256"

echo "Built audio-only FFmpeg archive:"
ls -lh "$PREFIX"/bin/*.dll "$ZIP_PATH"
cat "$ZIP_PATH.sha256"
