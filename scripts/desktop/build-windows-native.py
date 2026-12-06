from pathlib import Path
import json,subprocess,hashlib,urllib.request,zipfile,ctypes,sys,os,shutil
ROOT=Path(__file__).resolve().parents[2]
TOOLS=ROOT/'.toolchain/desktop-windows'
# The NuGet generator is x86; name the actual metadata source rather than relying on WOW64 redirection.
METADATA=Path(os.environ.get('WINDIR',r'C:\Windows'))/'SysWOW64/WinMetadata'
if not METADATA.is_dir():METADATA=Path(os.environ.get('WINDIR',r'C:\Windows'))/'System32/WinMetadata'
VERSION='3.0.260818.1'
URL=f'https://api.nuget.org/v3-flatcontainer/microsoft.windows.cppwinrt/{VERSION}/microsoft.windows.cppwinrt.{VERSION}.nupkg'
SHA='a8993608ae9263a8288e1a1d9ee2684a5632f4acc59e1e89ddd86b3b889a7367'
LIBS=['api-ms-win-core-winrt-l1-1-0','api-ms-win-core-winrt-string-l1-1-0','api-ms-win-core-winrt-error-l1-1-0','api-ms-win-core-winrt-error-l1-1-1','ole32','oleaut32','uuid','user32','shell32','advapi32','dnsapi','mfplat','mfreadwrite','mfuuid']
def prepare():
 directory=TOOLS/f'microsoft.windows.cppwinrt-{VERSION}'
 archive=directory/'package.nupkg'
 if not archive.exists():
  directory.mkdir(parents=True,exist_ok=True)
  with urllib.request.urlopen(URL,timeout=60) as response:data=response.read()
  if hashlib.sha256(data).hexdigest()!=SHA:raise RuntimeError('C++/WinRT package checksum mismatch')
  archive.write_bytes(data)
 if hashlib.sha256(archive.read_bytes()).hexdigest()!=SHA:raise RuntimeError('Cached C++/WinRT package checksum mismatch')
 if not (directory/'bin/cppwinrt.exe').exists():
  with zipfile.ZipFile(archive) as package:
   for item in package.namelist():
    p=Path(item)
    if p.is_absolute() or '..' in p.parts:raise RuntimeError('Unsafe SDK archive path')
   package.extractall(directory)
 generator=directory/'bin/cppwinrt.exe'
 with zipfile.ZipFile(archive) as package:
  if generator.read_bytes()!=package.read('bin/cppwinrt.exe'):raise RuntimeError('Extracted generator differs from the pinned archive')
 signature_env=os.environ.copy();signature_env.pop("PSModulePath",None)
 signature=subprocess.run([shutil.which('pwsh') or 'powershell','-NoProfile','-NonInteractive','-Command',
  "$s=Get-AuthenticodeSignature -LiteralPath '"+str(generator).replace("'","''")+"'; if($s.Status -ne 'Valid' -or $s.SignerCertificate.Subject -notmatch 'O=Microsoft Corporation'){exit 1}"],check=True,env=signature_env)
 include=TOOLS/'include'
 projection_inputs={'packageSha256':SHA,'metadata':{file.name:hashlib.sha256(file.read_bytes()).hexdigest() for file in METADATA.glob('*.winmd')}}
 stamp=TOOLS/'projection-inputs.json'
 if not stamp.exists() or json.loads(stamp.read_text())!=projection_inputs or not (include/'winrt/Windows.Media.Control.h').exists():
  subprocess.run([str(generator),'-input',str(METADATA),'-output',str(include)],check=True)
  stamp.write_text(json.dumps(projection_inputs,indent=2)+"\n")
 return include

def build(sources,output,shared=False):
 include=prepare()
 zig=next((ROOT/'.toolchain/desktop-native/zig-0.15.2').rglob('zig.exe'))
 sources=[sources] if isinstance(sources,str) else list(sources)
 output=Path(output);output.parent.mkdir(parents=True,exist_ok=True)
 command=[str(zig),'c++','-target','x86_64-windows-gnu','-std=c++20','-O2','-fms-extensions','-I'+str(include)]+[str(ROOT/source) for source in sources]
 if shared:command+=['-shared']
 if any(source.endswith('observer.cpp') for source in sources):command+=['-municode']
 command+=['-l'+lib for lib in LIBS]+['-o',str(output)]
 subprocess.run(command,cwd=ROOT,check=True)
 metadata={file.name:hashlib.sha256(file.read_bytes()).hexdigest() for file in METADATA.glob('*.winmd')}
 receipt={'windowsMetadataSource':str(METADATA),'windowsMetadataSha256':metadata,'generatorAuthenticode':'Valid Microsoft Corporation','compiler' :'zig-0.15.2','cppwinrt':VERSION,'packageSha256':SHA,'command':command,'outputSha256':hashlib.sha256(output.read_bytes()).hexdigest()}
 (output.parent/(output.name+'.build.json')).write_text(json.dumps(receipt,indent=2)+'\n')
 return output
if __name__=='__main__':
 ctypes.windll.kernel32.SetErrorMode(0x8003)
 if '--spike' in sys.argv:
  output=build('native/riff-windows/spike.cpp',ROOT/'artifacts/desktop/phase4/spike.exe')
  subprocess.run([str(output)],check=True)
 else:
  build(['native/riff-windows/riff_windows.cpp','native/riff-windows/riff_video.cpp'],ROOT/'desktop/build/native/riff_windows.dll',True)
  build('native/riff-windows/observer.cpp',ROOT/'artifacts/desktop/phase4/windows-observer.exe')
