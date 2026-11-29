#!/usr/bin/env bash
# Packages the finished Linux jpackage app-image into a portable x86_64 AppImage.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
VERSION="${1:-0.45.0}"
APP_IMAGE="${ROOT}/desktop/build/compose/binaries/main/app/Riff"
OUT_DIR="${ROOT}/desktop/build/riff-installer"
APPDIR="${ROOT}/desktop/build/riff-appdir"
TOOL="${APPIMAGETOOL:-appimagetool}"

if [[ ! -x "${APP_IMAGE}/bin/Riff" ]]; then
  echo "Missing Linux app image at ${APP_IMAGE}/bin/Riff. Run :desktop:createDistributable first." >&2
  exit 1
fi
if [[ ! -f "${APP_IMAGE}/lib/app/native/libriff_audio.so" ]]; then
  echo "Missing libriff_audio.so inside ${APP_IMAGE}/lib/app/native" >&2
  exit 1
fi

rm -rf "${APPDIR}"
mkdir -p "${APPDIR}/usr" "${OUT_DIR}"
cp -a "${APP_IMAGE}/." "${APPDIR}/usr/"
cp "${ROOT}/desktop/packaging/riff.png" "${APPDIR}/riff.png"
cp "${ROOT}/desktop/packaging/linux/riff.desktop" "${APPDIR}/riff.desktop"

cat > "${APPDIR}/AppRun" <<'EOF'
#!/usr/bin/env bash
HERE="$(dirname "$(readlink -f "$0")")"
exec "${HERE}/usr/bin/Riff" "$@"
EOF
chmod +x "${APPDIR}/AppRun"

OUT_FILE="${OUT_DIR}/Riff-${VERSION}-linux-x64.AppImage"
rm -f "${OUT_FILE}"
ARCH=x86_64 "${TOOL}" --appimage-extract-and-run "${APPDIR}" "${OUT_FILE}" || ARCH=x86_64 "${TOOL}" "${APPDIR}" "${OUT_FILE}"
chmod +x "${OUT_FILE}"
echo "Built AppImage: ${OUT_FILE}"
