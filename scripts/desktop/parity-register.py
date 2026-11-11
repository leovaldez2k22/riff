"""Maintain complete Android file coverage; full parity is required before Phase 11."""
import argparse
import pathlib
import sys

ROOT=pathlib.Path(__file__).resolve().parents[2]
REGISTER=ROOT/'docs/desktop/parity-register.md'
STATES={'ported','adapted','not applicable','owner exception','to do'}
EXCEPTIONS={'CastPicker','CastSupport','VoiceSearchController','NativeVideo','InlineYouTubeVideo','MusicVideoPairing','OfficialVideoPolicy'}
PHONE={'Widgets','EncoreWidget','PlaybackTile','AppShortcuts','StatusBarTone','UiHaptics','StretchOverscroll','PredictiveBack','TabHitTest','ShellRail','CarBrowse','CarLibrary'}
def inventory():
    return sorted(p.relative_to(ROOT).as_posix() for source in ['app/src/main/java','app/src/plus/java','app/src/riff/java'] for p in (ROOT/source).rglob('*.kt'))
def read_rows():
    rows={}
    if REGISTER.exists():
        for line in REGISTER.read_text(encoding='utf-8').splitlines():
            if not line.startswith('| app/'):continue
            path,state,evidence=[cell.strip() for cell in line.strip('|').split('|')]
            if path in rows:raise ValueError('Duplicate row: '+path)
            if state not in STATES:raise ValueError('Invalid status: '+state)
            rows[path]=(state,evidence)
    return rows

def main():
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--refresh',action='store_true');parser.add_argument('--coverage-only',action='store_true');args=parser.parse_args()
    files=inventory();rows=read_rows()
    feature_text=REGISTER.read_text(encoding="utf-8").split("## Numbered feature audit",1)[-1] if REGISTER.exists() and "## Numbered feature audit" in REGISTER.read_text(encoding="utf-8") else None
    if args.refresh:
        for path in files:
            if path in rows:continue
            name=pathlib.Path(path).stem
            if name in EXCEPTIONS:rows[path]=('owner exception','D9: owner excluded Cast, voice search and video from the first desktop release on 8 November 2026.')
            elif name in PHONE:rows[path]=('not applicable','Android system/phone integration; desktop alternatives remain in their own plan tasks.')
            else:rows[path]=('to do','Audit and map to the relevant Phase 6–12 task; file existence alone does not establish parity.')
        text='# Android / desktop parity register\n\nD9 was explicitly resolved on 8 November 2026: Cast, voice search and video are excluded from the first desktop release. No other exception is inferred.\n\nEach Android Kotlin file has a row. `to do` is unfinished work, not accepted parity. Full zero-unfinished verification is required before Phase 11. Run the script with `--coverage-only` while implementing the remaining phases; its default mode rejects unfinished rows.\n\n| Android file | Status | Desktop evidence or remaining task |\n| --- | --- | --- |\n'
        text+=''.join('| '+path+' | '+rows[path][0]+' | '+rows[path][1]+' |\n' for path in files)
        if feature_text is not None:text+="\n## Numbered feature audit"+feature_text
        REGISTER.write_text(text,encoding='utf-8')
    missing=set(files)-rows.keys();obsolete=rows.keys()-set(files)
    if missing or obsolete:
        print('Missing rows:',*sorted(missing),sep='\n');print('Obsolete rows:',*sorted(obsolete),sep='\n');return 1
    features={}
    for line in REGISTER.read_text(encoding='utf-8').splitlines():
        if not line.startswith('| Feature '):continue
        label,state,evidence=[cell.strip() for cell in line.strip('|').split('|')]
        if label=='Feature':continue
        number=int(label.removeprefix('Feature '))
        if number in features or state not in STATES:raise ValueError('Invalid feature row: '+label)
        features[number]=state
    if set(features)!=set(range(1,36)):
        print('The numbered feature audit must cover features 1 through 35 exactly.');return 1
    unfinished=[p for p in files if rows[p][0]=='to do']+[f'Feature {n}' for n,state in features.items() if state=='to do']
    print(f'Coverage: {len(files)} Android files, zero missing rows; {len(unfinished)} unfinished parity rows.')
    if unfinished and not args.coverage_only:
        print('Full parity acceptance is open; use --coverage-only solely to check inventory coverage.');return 1
    return 0
if __name__=='__main__':sys.exit(main())
