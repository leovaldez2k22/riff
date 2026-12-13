from pathlib import Path
import argparse
import json
import zipfile
import hashlib
import re

parser=argparse.ArgumentParser(description="Audit the current desktop distributable without launching it.")
parser.add_argument("--report",type=Path,default=Path("artifacts/desktop/package-audit.json"))
args=parser.parse_args()
root=Path(__file__).resolve().parents[2]
release_dist=root/'desktop/build/compose/binaries/main-release/app'
dist=release_dist if release_dist.is_dir() else root/'desktop/build/compose/binaries/main/app'
apps=[p for p in dist.iterdir() if p.is_dir()]
assert len(apps)==1,apps
app=apps[0]
jars=[]
for candidate in (app/'app').glob('*.jar'):
    with zipfile.ZipFile(candidate) as archive:
        if 'com/musicglass/desktop/MainKt.class' in archive.namelist():jars.append(candidate)
assert len(jars)==1,jars
jar=jars[0]
with zipfile.ZipFile(jar) as archive:
    names=archive.namelist()
    for excluded in ['BlendConfigurationTest','TransitionTileTest','MixerSpanRingTest','SteadyRenderAllocationTest','PhaseSixGallery','CollectionNavigationTest','OffscreenGallery','PointerContractsTest','PopupAndMotionTest','DesktopHostTestFixture','WindowsPlatformAcceptance','AndroidArtworkPalette','PhaseSixCatalogProbe','PublicFeedTest','LibraryTableTest','SupportParityTest','AudioPresentationContractTest','PresentedPlaybackHostTest','PresentedListeningHistoryTest','PresentedSessionMigrationTest','SilenceSkipTest','SilenceMixerContractTest','SilenceAcquisitionTest','SilenceSettingsTest','AnalysisSnapshotContractTest','StreamingPolicyTest','StreamingSettingsTest','OriginalAudioPolicyTest','OriginalAudioEngineTest','DesktopSoundPolicyTest','StreamingPolicyLiveProbe','OutputDeviceContractTest','OutputDeviceControlsTest','LyricsFollowTest','LyricsLoadPolicyTest','LyricsSourceLadderTest','LyricsHttpTransportTest','LyricsVersionCheckTest','LyricsSourceLiveProbe','LyricsToolsTest','DesktopLyricsRomanizeParityTest','PhaseEightGallery']:
        assert not any(excluded in name for name in names),excluded
    for resource,source in [('META-INF/licenses/MATERIAL-ICONS-APACHE-2.0.txt','licenses/MATERIAL-ICONS-APACHE-2.0.txt'),('META-INF/material-icon-sources.json','desktop/src/main/resources/META-INF/material-icon-sources.json'),('META-INF/NOTICE.md','NOTICE.md')]:
        assert archive.read(resource).replace(b'\r\n',b'\n')==(root/source).read_bytes().replace(b'\r\n',b'\n'),resource
    for required in ['com/musicglass/desktop/MixerSpanRing.class','com/musicglass/desktop/NativeAudioState.class','com/musicglass/desktop/TransitionTileKt.class','com/musicglass/desktop/AudioPresentation.class','com/musicglass/desktop/AudibleEntry.class','com/musicglass/desktop/PresentedPlaybackKt.class','com/musicglass/desktop/FloatSilenceMeter.class','com/musicglass/desktop/SilenceTailAnalysis.class','com/musicglass/desktop/CachedTailByteSource.class','com/musicglass/desktop/DesktopStreamingPolicy.class','com/musicglass/desktop/DesktopOriginalAudioTransport.class','com/musicglass/desktop/AudioEndpoint.class','com/musicglass/desktop/OutputDeviceState.class','com/musicglass/desktop/LyricsSourceLadder.class','com/musicglass/desktop/LyricsHttpEngine.class','com/musicglass/desktop/LyricsFollowState.class','com/musicglass/desktop/LyricsPanelKt.class','com/musicglass/desktop/LyricsTimingKt.class','com/musicglass/desktop/LyricsShareKt.class','com/musicglass/desktop/LyricImageTransferable.class']:
        assert required in names,required
    contract=(root/'desktop/src/main/kotlin/com/musicglass/desktop/AudioContract.kt').read_text(encoding='utf-8')
    protocol=re.search(r'const val BUILD_ID = "([^"]+)"',contract).group(1)
    assert protocol.encode() in archive.read('com/musicglass/desktop/AudioProtocol.class'),'Packaged protocol is stale'
    assert 'riff-launcher.xml' in names
    assert archive.read('CHANGELOG.md').replace(b'\r\n',b'\n')==(root/'CHANGELOG.md').read_bytes().replace(b'\r\n',b'\n')
    assert not any('phase6/radio-single-item.json' in name for name in names)
bridge=app/'app/native/riff_windows.dll'
if not bridge.exists():bridge=app/'native/riff_windows.dll'
assert bridge.exists(),bridge
built=root/'desktop/build/native/riff_windows.dll'
assert bridge.read_bytes()==built.read_bytes()
audio_bridge=bridge.with_name('riff_audio.dll')
assert audio_bridge.is_file() and audio_bridge.read_bytes()==(root/'desktop/build/native/riff_audio.dll').read_bytes(),'Packaged audio bridge is stale'
webview_bridge=bridge.with_name('riff_webview.dll')
assert webview_bridge.is_file() and webview_bridge.read_bytes()==(root/'desktop/build/native/riff_webview.dll').read_bytes(),'Packaged webview bridge is stale'
webview_loader=bridge.with_name('WebView2Loader.dll')
assert webview_loader.is_file() and webview_loader.read_bytes()==(root/'desktop/build/native/WebView2Loader.dll').read_bytes(),'Packaged WebView2Loader is stale'
report={'distribution':str(app),'mainJar':jar.name,'mainJarSha256':hashlib.sha256(jar.read_bytes()).hexdigest(),'windowsBridgeSha256':hashlib.sha256(bridge.read_bytes()).hexdigest(),'audioBridgeSha256':hashlib.sha256(audio_bridge.read_bytes()).hexdigest(),'webviewBridgeSha256':hashlib.sha256(webview_bridge.read_bytes()).hexdigest(),'testHarnessExcluded':True,'iconLicenseAndProvenanceMatch':True,'launcherPresent':True,'visibleApplicationLaunched':False,'packagedProtocol':protocol,'currentTransitionClassesPresent':True}
report_path=(root/args.report).resolve()
report_path.parent.mkdir(parents=True,exist_ok=True)
report_path.write_text(json.dumps(report,indent=2)+'\n',encoding='utf-8')
print(json.dumps(report,indent=2))
