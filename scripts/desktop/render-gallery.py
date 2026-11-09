"""Render the desktop gallery with test-memory audio and no native windows."""
import argparse
import datetime
import hashlib
import json
import os
import pathlib
import re
import statistics
import struct
import subprocess

ROOT = pathlib.Path(__file__).resolve().parents[2]

def source_digest():
    digest = hashlib.sha256()
    files = sorted((ROOT / 'desktop/src').rglob('*'))
    for path in files:
        if path.is_file():
            digest.update(path.relative_to(ROOT).as_posix().encode())
            digest.update(path.read_bytes())
    return digest.hexdigest()

def validate_gallery(output):
    manifest = json.loads((output / 'manifest.json').read_text())
    if manifest['windowCount'] != 0:
        raise ValueError('Renderer opened a native window')
    images = manifest['images']
    model = (ROOT / 'desktop/src/main/kotlin/com/musicglass/desktop/WorkspaceModels.kt').read_text()
    routes = re.findall(r'^    (\w+)\("', model.split('/** Stable queue')[0], re.MULTILINE)
    expected = {f'{route}-{width}x{height}-{scale}.png' for route in routes for width, height in [(1280,800),(1920,1080),(800,600)] for scale in ['1.0','1.5']}
    expected |= {f'Mini{mode}-360x{height}-{scale}.png' for mode,height in [('Compact',160),('Expanded',460)] for scale in ['1.0','1.5']}
    qualities = ['Full','Reduced','Frost','Solid']
    expected |= {f'Glass-{quality}-480x240-1.0.png' for quality in qualities}
    expected |= {f'Cover-{cover}-{quality}-1280x800-1.0.png' for cover in ['Dark','Bright','White'] for quality in qualities}
    expected |= {f'State-{state}-{width}x{height}-{scale}.png' for state in ['HomeLoading','HomeFailed','HomeOffline','HomeMood','LibraryLoaded','AlbumsLoaded','ArtistsLoaded','EncoreLoaded','DownloadsLoaded'] for width,height in [(1280,800),(800,600)] for scale in ['1.0','1.5']}
    expected |= {f'Lyrics-{surface}-{mode}-{motion}-{width}x{height}-1.0.png' for surface in ['Inspector','Player','Mini'] for mode in ['Original','Romanized','Both'] for motion in ['Full','Reduced'] for width,height in ([(360,460)] if surface == 'Mini' else [(1280,800),(800,600)])}
    expected |= {f'Lyrics-Timing-{width}x{height}-1.0.png' for width,height in [(1280,800),(800,600)]}
    if len(images) != len(expected) or len({row['file'] for row in images}) != len(expected) or {row['file'] for row in images} != expected:
        raise ValueError('Gallery does not cover all required routes, sizes, densities and qualities')
    for row in images:
        if pathlib.Path(row['file']).name != row['file']:
            raise ValueError('Unsafe image path')
        path = output / row['file']
        data = path.read_bytes()
        if not data.startswith(b'\x89PNG\r\n\x1a\n') or len(data) != row['bytes']:
            raise ValueError('Invalid PNG: ' + path.name)
        size = re.search(r'-(\d+)x(\d+)-(\d+(?:\.\d+)?)\.png$', path.name)
        width,height,scale = int(size[1]),int(size[2]),float(size[3])
        if len(data) < 24 or struct.unpack('>II', data[16:24]) != (int(width*scale),int(height*scale)):
            raise ValueError('PNG dimensions do not match requested density: ' + path.name)
        if hashlib.sha256(data).hexdigest() != row['sha256']:
            raise ValueError('Image checksum mismatch: ' + path.name)
    return manifest

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=pathlib.Path)
    parser.add_argument('--offline', action='store_true')
    args = parser.parse_args()
    output = (args.output or ROOT / 'artifacts/desktop/gallery' / datetime.datetime.now().strftime('%Y%m%d-%H%M%S')).resolve()
    common = subprocess.check_output(['git', 'rev-parse', '--git-common-dir'], cwd=ROOT, text=True).strip()
    checkout = (ROOT / common).resolve().parent
    env = os.environ.copy()
    env.setdefault('JAVA_HOME', str(next((checkout / '.toolchain').glob('jdk-21*'))))
    env.setdefault('GRADLE_USER_HOME', str(checkout / '.toolchain/gradle-user-home'))
    env.setdefault('ANDROID_HOME', str(checkout / '.toolchain/sdk'))
    env.setdefault('ANDROID_SDK_ROOT', env['ANDROID_HOME'])
    before = source_digest()
    command = [str(pathlib.Path(env['JAVA_HOME']) / 'bin/java.exe'), '-classpath', str(ROOT / 'gradle/wrapper/gradle-wrapper.jar'), 'org.gradle.wrapper.GradleWrapperMain', ':desktop:renderGallery', '-PriffDesktop=true', '-Pkotlin.compiler.execution.strategy=in-process', '-PriffGalleryOutput=' + str(output), '--console=plain']
    if args.offline:
        command.append('--offline')
    subprocess.run(command, cwd=ROOT, env=env, check=True)
    if before != source_digest():
        raise RuntimeError('Sources changed during rendering; rerun against stable sources')
    manifest = validate_gallery(output)
    times = sorted(row['rasterRenderNs'] / 1e6 for row in manifest['images'])
    report = {'sourceSha256': before, 'images': len(times), 'medianRasterMs': statistics.median(times), 'p95RasterMs': times[int((len(times)-1)*.95)], 'measurement': 'single raster snapshot, excludes PNG encoding; not display FPS'}
    (output / 'verification.json').write_text(json.dumps(report, indent=2) + '\n')
    print(json.dumps(report))
    print(output)

if __name__ == '__main__':
    main()
