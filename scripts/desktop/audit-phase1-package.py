"""Verify packaged production separation and record native PE imports/digests.

Audits a release image: a test image (-PriffAcceptanceImage=true) fails, by design (PLAN.md Task 3.8)."""
from pathlib import Path
import zipfile,struct,json,hashlib,re
root=Path.cwd()
release_image=root/'desktop/build/compose/binaries/main-release/app/Riff'
image=release_image if release_image.is_dir() else root/'desktop/build/compose/binaries/main/app/Riff'
app=image/'app'
for exe in ('Riff.exe','RiffAudioWorker.exe'):assert (image/exe).is_file()
assert not (image/'RiffAcceptance.exe').exists() and not (app/'RiffAcceptance.cfg').exists(),'Test image: the acceptance launcher is present'
harness=re.compile(r'(Acceptance|Soak|CatalogProbe|VerificationProbe|ValidationMain)(\$.*)?\.class$')
for cfg in ('Riff.cfg','RiffAudioWorker.cfg'):
 text=(app/cfg).read_text();assert '-Driff.native.dir=$APPDIR/native' in text
 assert '-Djna.boot.library.path=$APPDIR/native' in text
 assert not '.toolchain' in text
worker=(app/'RiffAudioWorker.cfg').read_text();assert 'app.mainclass=com.musicglass.desktop.AudioWorkerMain' in worker
for jar in app.glob('*.jar'):
 with zipfile.ZipFile(jar) as archive:
  entries=archive.namelist()
  assert not any(name.split('/')[-1].startswith(('FixtureTracks','SyntheticTrackSource','ArtworkDeckFixture','GalleryKt','DesktopAudioBackend','DesktopDatabase')) for name in entries), f'Production fixture/old fallback in {jar.name}'
  leaked=[name for name in entries if name.startswith('com/musicglass/') and harness.search(name.split('/')[-1])]
  assert not leaked,f'Harness classes in {jar.name}: {leaked[:5]}'
  assert not any(name.endswith(('.mp3','.flac','.m4a','.webm','.aac','.opus','.ogg','.wav','.f32')) for name in entries),f'Acceptance media bundled in {jar.name}'
expected_license=(root/'licenses/ICU4J-78.3-LICENSE.txt').read_bytes()
assert expected_license.startswith(b'UNICODE LICENSE V3')
assert any(zipfile.ZipFile(jar).read('META-INF/licenses/ICU4J-78.3-LICENSE.txt')==expected_license for jar in app.glob('*.jar') if 'META-INF/licenses/ICU4J-78.3-LICENSE.txt' in zipfile.ZipFile(jar).namelist()), 'ICU license missing or changed in package'

def imports(path):
 data=path.read_bytes();pe=struct.unpack_from('<I',data,0x3c)[0];assert data[pe:pe+4]==b'PE\0\0'
 sections=struct.unpack_from('<H',data,pe+6)[0];optional_size=struct.unpack_from('<H',data,pe+20)[0];optional=pe+24
 assert struct.unpack_from('<H',data,optional)[0]==0x20b,'Not x64 PE32+'
 tables=optional+112;section_start=optional+optional_size
 def rva(value):
  for index in range(sections):
   entry=section_start+40*index;size,address,raw_size,raw=struct.unpack_from('<IIII',data,entry+8)
   if address<=value<address+max(size,raw_size):return raw+value-address
  raise ValueError('PE RVA outside sections')
 directory,size=struct.unpack_from('<II',data,tables+8)
 result=[]
 if directory:
  entry=rva(directory)
  for index in range(1024):
   descriptor=struct.unpack_from('<IIIII',data,entry+20*index)
   if not any(descriptor):break
   position=rva(descriptor[3]);result.append(data[position:data.index(b'\0',position)].decode('ascii'))
 return sorted(result)
# The protocol the packaged worker speaks, read from the source so the report can't go stale.
protocol=re.search(r'BUILD_ID = "(riff-audio/[0-9.]+)"',(root/'desktop/src/main/kotlin/com/musicglass/desktop/AudioContract.kt').read_text(encoding='utf-8')).group(1)
report={'workerProtocol':protocol,'native':{}}
for path in (app/'native').glob('*.dll'):
 report['native'][path.name]={'bytes':path.stat().st_size,'sha256':hashlib.sha256(path.read_bytes()).hexdigest(),'imports':imports(path)}
# Task 11.3 + T10.3 (BOOT-09) + 11 Dec start-up audit: every native library the image ships, Riff's own plus
# pre-extracted jnidispatch.dll and sqlitejdbc.dll.
required={'riff_audio.dll','riff_windows.dll','riff_webview.dll','WebView2Loader.dll','jnidispatch.dll','sqlitejdbc.dll',
          'avcodec-62.dll','avformat-62.dll','avutil-60.dll','swresample-6.dll'}
assert set(report['native'])==required,f"native set changed: {sorted(set(report['native'])^required)}"
# Runtime needs on a machine with no developer tools: each import is a DLL shipped beside it or one every Windows 10
# (22H2) and 11 x64 install has. A compiler runtime (MSVC, MinGW) would need a redistributable the installer does not carry.
system=re.compile(r'^(api-ms-win-.*|ext-ms-win-.*|kernel32|kernelbase|user32|gdi32|advapi32|ole32|oleaut32|shell32|shlwapi|'
                  r'ws2_32|bcrypt|crypt32|secur32|winmm|mfplat|mf|mfreadwrite|mfuuid|avrt|propsys|combase|ntdll|dwmapi|'
                  r'uxtheme|version|ucrtbase|msvcrt|winhttp|iphlpapi|ncrypt|userenv|powrprof|dnsapi|windowscodecs|'
                  r'mmdevapi|setupapi|cfgmgr32|comctl32|comdlg32|imm32|d3d11|dxgi|d2d1|dwrite|wininet|urlmon|'
                  r'runtimeobject|coremessaging|psapi|dbghelp|normaliz|shcore|rpcrt4|wintrust|msimg32|usp10|bcryptprimitives)\.dll$',re.I)
shipped={name.lower() for name in report['native']}
for name,entry in report['native'].items():
 foreign=[dll for dll in entry['imports'] if dll.lower() not in shipped and not system.match(dll)]
 assert not foreign,f'{name} needs {foreign}, which a clean Windows install does not have'
# The Java side of the inventory: every jar the image runs, with its digest, for docs/desktop/sbom.md.
report['jars']={jar.name:hashlib.sha256(jar.read_bytes()).hexdigest() for jar in sorted(app.glob('*.jar'))}
(root/'artifacts/desktop/phase1/package-audit.json').write_text(json.dumps(report,indent=2))
print('PACKAGED_PHASE1_AUDIT_PASS',len(report['native']),'native libraries,',len(report['jars']),'jars; no production fixtures, harnesses, generated audio or development JVM path')
