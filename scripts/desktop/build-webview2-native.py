from pathlib import Path
import importlib.util,subprocess,hashlib,json,shutil,re,uuid
ROOT=Path(__file__).resolve().parents[2]
spec=importlib.util.spec_from_file_location('webview_sdk',ROOT/'scripts/desktop/prepare-webview2-sdk.py');sdk_module=importlib.util.module_from_spec(spec);spec.loader.exec_module(sdk_module)
def build():
 sdk=sdk_module.prepare()
 # Microsoft's SDK declares MSVC UUID attributes; MinGW needs its normal template declarations too.
 header=(sdk/'build/native/include/WebView2.h').read_text(encoding='utf-8')
 lines=['#pragma once','#ifdef __MINGW32__']
 for value,name in re.findall(r'MIDL_INTERFACE\("([0-9A-Fa-f-]+)"\)\s*(ICore\w+)',header):
  u=uuid.UUID(value);v=u.fields;tail=list(u.bytes[8:])
  lines.append('__CRT_UUID_DECL('+name+','+','.join(hex(x) for x in [v[0],v[1],v[2],*tail])+')')
 if len(lines)<10:raise RuntimeError('SDK interface UUID declarations were not found')
 (sdk/'WebView2GuidCompat.h').write_text('\n'.join(lines+['#endif'])+'\n')
 zig=next((ROOT/'.toolchain/desktop-native/zig-0.15.2').rglob('zig.exe'))
 out=ROOT/'desktop/build/native';out.mkdir(parents=True,exist_ok=True)
 command=[str(zig),'c++','-target','x86_64-windows-gnu','-std=c++20','-O2','-fms-extensions','-DUNICODE','-D_UNICODE','-shared','-I'+str(ROOT/'native/riff-webview/compat'),'-I'+str(sdk),'-I'+str(sdk/'build/native/include'),str(ROOT/'native/riff-webview/riff_webview.cpp')]
 command+=['-l'+name for name in ['ole32','user32','shell32','advapi32']]+['-o',str(out/'riff_webview.dll')]
 subprocess.run(command,cwd=ROOT,check=True)
 shutil.copyfile(sdk/'build/native/x64/WebView2Loader.dll',out/'WebView2Loader.dll')
 receipt={'status':'PASS','compiler':'existing Zig 0.15.2 / MinGW','sdk':'Microsoft.Web.WebView2 1.0.3650.58','noRuntimeInstalled':True,'files':{p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in [out/'riff_webview.dll',out/'WebView2Loader.dll']}}
 (out/'riff_webview.build.json').write_text(json.dumps(receipt,indent=2)+'\n')
if __name__=='__main__':build()
