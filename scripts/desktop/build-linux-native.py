#!/usr/bin/env python3
"""Builds desktop/build/native/libriff_audio.so on Linux (FFmpeg + PulseAudio/PipeWire + vendored SoundTouch)."""

from __future__ import annotations

import os
import shlex
import shutil
import subprocess
import sys
import tarfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
NATIVE_DIR = ROOT / "native" / "riff-audio"
OUT_DIR = ROOT / "desktop" / "build" / "native"
WORK_DIR = ROOT / "desktop" / "build" / "native-linux-work"


def run(cmd: list[str], **kwargs):
    print("+", " ".join(shlex.quote(c) for c in cmd), flush=True)
    subprocess.run(cmd, check=True, **kwargs)


def pkg_config(flag: str, packages: list[str]) -> list[str]:
    out = subprocess.check_output(["pkg-config", flag, *packages], text=True)
    return shlex.split(out)


def find_jni_includes() -> list[str]:
    java_home = os.environ.get("JAVA_HOME")
    if not java_home:
        javac = shutil.which("javac")
        if javac:
            java_home = str(Path(javac).resolve().parents[1])
    if not java_home:
        raise RuntimeError("JAVA_HOME is not set and javac was not found on PATH")
    inc = Path(java_home) / "include"
    inc_linux = inc / "linux"
    if not (inc / "jni.h").is_file() or not inc_linux.is_dir():
        raise RuntimeError(f"JNI headers missing under {inc}")
    return [f"-I{inc}", f"-I{inc_linux}"]


def extract_soundtouch() -> Path:
    tarball = NATIVE_DIR / "vendor" / "soundtouch-2.4.1.tar.gz"
    if not tarball.is_file():
        raise RuntimeError(f"Missing vendored SoundTouch archive: {tarball}")
    target = WORK_DIR / "soundtouch"
    marker = target / "include" / "SoundTouch.h"
    if marker.is_file():
        return target
    if target.exists():
        shutil.rmtree(target)
    WORK_DIR.mkdir(parents=True, exist_ok=True)
    with tarfile.open(tarball, "r:gz") as tf:
        tf.extractall(WORK_DIR)
    extracted = next(WORK_DIR.glob("soundtouch*"))
    if extracted != target:
        extracted.rename(target)
    if not marker.is_file():
        raise RuntimeError(f"SoundTouch header not found after extraction under {target}")
    return target


def main() -> int:
    if not sys.platform.startswith("linux"):
        print("Skipping Linux native audio build on non-Linux host.")
        return 0
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    st_root = extract_soundtouch()
    st_src_dir = st_root / "source" / "SoundTouch"
    st_sources = sorted(
        str(p)
        for p in st_src_dir.glob("*.cpp")
        if p.name not in {"mmx_optimized.cpp", "sse_optimized.cpp"}
    )
    pkgs = ["libavformat", "libavcodec", "libswresample", "libavutil", "libpulse-simple", "libpulse"]
    cflags = pkg_config("--cflags", pkgs)
    libs = pkg_config("--libs", pkgs)
    jni_flags = find_jni_includes()
    output_so = OUT_DIR / "libriff_audio.so"

    cmd = [
        os.environ.get("CXX", "g++"),
        "-std=c++17",
        "-O2",
        "-fPIC",
        "-shared",
        "-DSOUNDTOUCH_FLOAT_SAMPLES=1",
        f"-I{st_root / 'include'}",
        f"-I{st_src_dir}",
        *jni_flags,
        *cflags,
        str(NATIVE_DIR / "riff_audio_linux.cpp"),
        *st_sources,
        "-Wl,-rpath,$ORIGIN",
        "-o",
        str(output_so),
        *libs,
        "-lpthread",
    ]
    run(cmd)
    print(f"Built {output_so} ({output_so.stat().st_size} bytes)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
