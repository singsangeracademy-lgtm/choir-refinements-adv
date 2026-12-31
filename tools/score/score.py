#!/usr/bin/env python3
"""Printed music to MusicXML, MIDI and PDF, in two steps.

  score scan file.pdf      read the PDF, clean it, report what to check, open it in MuseScore
  score finish file.mscz   export the proofread file (.mscz or .mxl) and learn from the changes
"""
import argparse
import hashlib
import os
import shutil
import subprocess
import sys
import tempfile
from collections import Counter
from pathlib import Path

import checks
import finish
import fixes
import layout
import picture
import report
from common import convert, home, load, musescore, read_mxl, write_mxl

REPO = Path(__file__).resolve().parents[2]


def audiveris():
    if os.environ.get('AUDIVERIS'):
        return os.environ['AUDIVERIS']
    name = 'Audiveris.bat' if os.name == 'nt' else 'Audiveris'
    path = REPO / 'app/build/install/app/bin' / name
    if not path.exists():
        print('Building Audiveris (first time only)...')
        gradle = REPO / ('gradlew.bat' if os.name == 'nt' else 'gradlew')
        if subprocess.run([str(gradle), ':app:installDist'], cwd=REPO).returncode:
            sys.exit('Audiveris could not be built.')
    return str(path)


def read_pages(pdf, folder, pages):
    """Run Audiveris without any window; return the .mxl files, in order."""
    before = {p: p.stat().st_mtime_ns for p in folder.glob('*.mxl')}
    command = [audiveris(), '-batch', '-transcribe', '-export', '-output', str(folder)]
    if pages:
        command += ['-sheets', *pages.split(',')]
    log = folder / 'audiveris.txt'
    with open(log, 'w', encoding='utf-8') as out:
        code = subprocess.run([*command, '--', str(pdf)], stdout=out, stderr=subprocess.STDOUT).returncode
    found = sorted(p for p in folder.glob(f'{pdf.stem}*.mxl') if before.get(p) != p.stat().st_mtime_ns)
    if code or not found:
        sys.exit(f'Audiveris could not read this PDF. Details: {log}')
    return found


def scan(args):
    pdf = Path(args.pdf).expanduser().resolve()
    if not pdf.exists():
        sys.exit(f'No such file: {pdf}')
    base = home()
    folder = base / pdf.stem
    if (folder / 'raw').exists() and not args.again:
        sys.exit(f'{folder} already holds a scan. Add --again to redo it (your proofread file is kept).')
    raw = folder / 'raw'
    if raw.exists():
        shutil.rmtree(raw)
    raw.mkdir(parents=True)
    print('Reading the pages...')
    files, first = read_pages(pdf, raw, args.pages), 0
    places = picture.places(raw / f'{pdf.stem}.omr')
    for path in files:
        path.chmod(0o444)
        kept = hashlib.sha256(path.read_bytes()).hexdigest()
        root = read_mxl(path)
        fixed = fixes.apply_all(root, fixes.load_rules(base / 'rules.json'), args.time)
        clean = folder / f'{path.stem}-clean.mxl'
        write_mxl(root, clean)
        score = load(root)
        flags = checks.check_all(score)
        own = places[first:first + len(score.bars)]
        first += len(score.bars)
        if len(own) != len(score.bars) or (len(files) == 1 and len(places) != len(own)):
            print('  (pages and measures do not line up, so the report has no pictures of the print)')
            own = []
        for flag in flags if own else []:
            picture.compare(flag, score, own[flag.bar])
        page = folder / f'{path.stem}-report.html'
        count = report.write(page, path.stem, score, flags, own, fixed,
                             lambda source, tmp: layout.sheet(source, tmp), clean)
        assert kept == hashlib.sha256(path.read_bytes()).hexdigest()
        print(f'{path.stem}: {count} of {len(score.bars)} measures to check')
        print(f'  report  {page}\n  score   {clean}')
        if not args.no_open:
            show(clean, page)
    print('Next: correct it in MuseScore, save, then run: score finish <your file>')


def show(clean, page):
    if sys.platform.startswith('linux') and not (os.environ.get('DISPLAY') or os.environ.get('WAYLAND_DISPLAY')):
        print('  (no screen here, so MuseScore was not opened)')
        return
    if musescore():
        subprocess.Popen([musescore(), str(clean)], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    import webbrowser
    webbrowser.open(page.as_uri())


def done(args):
    proof = Path(args.file).expanduser().resolve()
    if not proof.exists():
        sys.exit(f'No such file: {proof}')
    base = home()
    clean = Path(args.scan).resolve() if args.scan else find_clean(base, proof)
    title = clean.name[:-len('-clean.mxl')]
    out = clean.parent / 'final'
    out.mkdir(exist_ok=True)
    mxl = out / f'{title}.mxl'
    with tempfile.TemporaryDirectory() as tmp:
        fresh = Path(tmp) / 'final.mxl'
        if proof.suffix.lower() == '.mxl':
            shutil.copyfile(proof, fresh)
        else:
            convert(proof, fresh)
        shutil.copyfile(fresh, mxl)
        convert(proof, out / f'{title}.mid')
        convert(layout.sheet(mxl, tmp, read_mxl(clean)), out / f'{title}.pdf')
    left = sorted((f for f in checks.check_beats(load(read_mxl(mxl))) if not f.quiet), key=lambda f: f.bar)
    print(f'Saved in {out}: {title}.mxl, {title}.mid, {title}.pdf')
    if left:
        bars = load(read_mxl(mxl)).bars
        print('Still worth a look (beats):', ', '.join(dict.fromkeys('m. ' + bars[f.bar] for f in left)))
    found = finish.diff(clean, proof)
    fresh, repeated = finish.learn(base, title, found)
    print(f'You changed {len(found)} things:', ', '.join(f'{n} {k}' for k, n in Counter(c[0] for c in found).most_common())
          or 'nothing')
    for rule in fresh:
        print(f'  new rule to consider: "{rule["from"]}" -> "{rule["to"]}" (seen {rule["seen"]} times)')
    if fresh:
        print(f'  to switch a rule on, set "enabled": true in {base / "rules.json"}')
    if repeated:
        print('  repeated so far:', ', '.join(f'{k} {n}' for k, n in sorted(repeated.items(), key=lambda i: -i[1])))


def find_clean(base, proof):
    near = [p for p in base.glob('*/*-clean.mxl') if proof.stem.startswith(p.name[:-len('-clean.mxl')])]
    if not near:
        sys.exit('I cannot tell which scan this belongs to. Add --scan path/to/NAME-clean.mxl')
    best = max(near, key=lambda p: len(p.name))
    if proof == best:
        sys.exit('This is the untouched file from the scan. Save your corrections under another name first, '
                 f'for example {proof.stem[:-6]}-proofread.mscz')
    return best


def main():
    parser = argparse.ArgumentParser(prog='score', description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(required=True)
    a = commands.add_parser('scan', help='read a PDF')
    a.add_argument('pdf')
    a.add_argument('--pages', help='only these pages, such as 1 or 3-8')
    a.add_argument('--time', help='time signature, when none is printed, such as 6/8')
    a.add_argument('--again', action='store_true', help='replace an earlier scan')
    a.add_argument('--no-open', action='store_true', help='do not open MuseScore')
    a.set_defaults(run=scan)
    b = commands.add_parser('finish', help='export a proofread file')
    b.add_argument('file')
    b.add_argument('--scan', help='the -clean.mxl file it came from')
    b.set_defaults(run=done)
    args = parser.parse_args()
    args.run(args)


if __name__ == '__main__':
    main()
