"""Owner-approved pinned SDK cache. Normal builds are offline; --download is explicit provisioning only."""
from pathlib import Path
import hashlib,json,urllib.request,zipfile,sys
ROOT=Path(__file__).resolve().parents[2]
def prepare(download=False):
 manifest=json.loads((ROOT/'native/riff-webview/dependencies.json').read_text())
 directory=ROOT/'.toolchain/webview2';directory.mkdir(parents=True,exist_ok=True)
 archive=directory/('microsoft.web.webview2.'+manifest['version']+'.nupkg')
 if not archive.is_file():
  if not download:raise RuntimeError('Approved WebView2 SDK is missing offline; explicit provisioning is required')
  with urllib.request.urlopen(manifest['source'],timeout=60) as response:
   if response.geturl()!=manifest['source']:raise RuntimeError('Unexpected SDK redirect')
   data=response.read(manifest['bytes']+1)
  if len(data)!=manifest['bytes'] or hashlib.sha256(data).hexdigest()!=manifest['sha256']:raise RuntimeError('SDK checksum differs')
  archive.write_bytes(data)
 if archive.stat().st_size!=manifest['bytes'] or hashlib.sha256(archive.read_bytes()).hexdigest()!=manifest['sha256']:raise RuntimeError('Cached SDK checksum differs')
 with zipfile.ZipFile(archive) as z:
  for name,expected in manifest['files'].items():
   data=z.read(name)
   if len(data)!=expected['bytes'] or hashlib.sha256(data).hexdigest()!=expected['sha256']:raise RuntimeError('Pinned SDK file differs: '+name)
   target=directory/'unpacked'/name;target.parent.mkdir(parents=True,exist_ok=True)
   if not target.is_file() or target.read_bytes()!=data:target.write_bytes(data)
 return directory/'unpacked'
if __name__=='__main__':print(prepare('--download' in sys.argv))
