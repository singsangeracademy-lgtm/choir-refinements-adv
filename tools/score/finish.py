"""Export the proofread score, and learn from what the user changed."""
import json
import tempfile
from collections import Counter, defaultdict
from datetime import date
from pathlib import Path

from common import convert, load, read_mxl
from fixes import load_rules

REPEATS = 3  # the same mistake this many times becomes a rule to consider


def through_musescore(path, folder):
    """Both files must go through MuseScore, so that only real edits are seen."""
    target = Path(folder) / (Path(path).stem + '-compare.musicxml')
    convert(path, target)
    return read_mxl(target)


def changes(old, new):
    """List what the user changed, as (kind, measure, part, from, to)."""
    a, b, result = load(old), load(new), []
    if (len(a.bars), len(a.parts)) != (len(b.bars), len(b.parts)):
        return [('structure', '', '', f'{len(a.parts)} parts, {len(a.bars)} measures',
                 f'{len(b.parts)} parts, {len(b.bars)} measures')]
    groups = [defaultdict(list), defaultdict(list)]
    for side, score in zip(groups, (a, b)):
        for n in score.notes:
            if n.step:
                side[n.bar, n.part, n.staff].append(n)
    show = lambda n: f'{n.name} beat {float(n.onset) + 1:g} length {float(n.length):g}'
    for spot in sorted(set(groups[0]) | set(groups[1])):
        bar, part, _ = spot
        note = lambda kind, x, y: result.append((kind, a.bars[bar], a.parts[part], x, y))
        gone, came = list(groups[0][spot]), list(groups[1][spot])

        def pair(kind, same):
            for n in list(gone):
                match = next((m for m in came if same(n, m)), None)
                if match:
                    gone.remove(n)
                    came.remove(match)
                    if kind:
                        note(kind, show(n), show(match))
                    if n.lyrics != match.lyrics:
                        note('lyric', ' '.join(n.lyrics), ' '.join(match.lyrics))

        pair('', lambda n, m: (n.name, n.onset, n.length) == (m.name, m.onset, m.length))
        pair('dot added', lambda n, m: (n.name, n.onset, n.length * 3 / 2) == (m.name, m.onset, m.length))
        pair('length', lambda n, m: (n.name, n.onset) == (m.name, m.onset))
        pair('moved', lambda n, m: n.name == m.name)
        pair('accidental', lambda n, m: (n.step, n.octave, n.onset) == (m.step, m.octave, m.onset))
        pair('octave', lambda n, m: (n.step, n.alter, n.onset) == (m.step, m.alter, m.onset))
        pair('pitch', lambda n, m: n.onset == m.onset)
        for n in gone:
            note('note removed', show(n), '')
            if any(n.lyrics):
                note('lyric', ' '.join(n.lyrics), '')
        for n in came:
            note('note added', '', show(n))
            if any(n.lyrics):
                note('lyric', '', ' '.join(n.lyrics))
    return result


def learn(home, title, found):
    """Add to the log of corrections; return newly repeated mistakes."""
    log = home / 'corrections.jsonl'
    old = [json.loads(line) for line in log.read_text(encoding='utf-8').splitlines()] if log.exists() else []
    old = [o for o in old if o['score'] != title]  # finishing twice must not count twice
    for kind, bar, part, x, y in found:
        old.append({'date': date.today().isoformat(), 'score': title, 'measure': bar, 'part': part,
                    'kind': kind, 'from': x, 'to': y})
    log.write_text(''.join(json.dumps(o, ensure_ascii=False) + '\n' for o in old), encoding='utf-8')
    path = home / 'rules.json'
    rules = load_rules(path)
    known = {(r.get('from'), r.get('to')) for r in rules}
    words = Counter((o['from'], o['to']) for o in old if o['kind'] == 'lyric' and o['from'] and o['to'])
    fresh = [{'kind': 'lyric', 'from': x, 'to': y, 'seen': n, 'enabled': False}
             for (x, y), n in words.items() if n >= REPEATS and (x, y) not in known]
    if fresh:
        path.write_text(json.dumps(rules + fresh, ensure_ascii=False, indent=1), encoding='utf-8')
    kinds = Counter(o['kind'] for o in old if o['kind'] != 'lyric')
    return fresh, {k: n for k, n in kinds.items() if n >= REPEATS}


def diff(clean, proof):
    with tempfile.TemporaryDirectory() as folder:
        (Path(folder) / 'a').mkdir(), (Path(folder) / 'b').mkdir()
        return changes(through_musescore(clean, Path(folder) / 'a'), through_musescore(proof, Path(folder) / 'b'))
