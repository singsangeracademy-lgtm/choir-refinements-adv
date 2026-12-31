"""Safe fixes only: nothing here may change a pitch or a rhythm that was read from the page."""
import json
import re
import xml.etree.ElementTree as ET
from collections import Counter
from fractions import Fraction

from common import is_piano, load


def bracket_voices(root):
    """Keep the vocal staves together in one bracket, apart from the piano brace."""
    plist = root.find('part-list')
    voices = [p for p in plist.findall('score-part') if not is_piano(p.findtext('part-name') or '')]
    if len(voices) < 2 or any(g.findtext('group-symbol') == 'bracket' for g in plist.findall('part-group')):
        return 0
    start = ET.Element('part-group', number='9', type='start')
    ET.SubElement(start, 'group-symbol').text = 'bracket'
    ET.SubElement(start, 'group-barline').text = 'no'
    plist.insert(list(plist).index(voices[0]), start)
    plist.insert(list(plist).index(voices[-1]) + 1, ET.Element('part-group', number='9', type='stop'))
    return 1


def drop_double_heads(root):
    """The same pitch written twice in one chord."""
    count = 0
    for measure in root.iter('measure'):
        seen = set()
        for note in list(measure.findall('note')):
            if note.find('chord') is None:
                seen = set()
            if note.find('pitch') is None:
                continue
            key = tuple(note.findtext(k) for k in ('staff', 'pitch/step', 'pitch/alter', 'pitch/octave'))
            if note.find('chord') is not None and key in seen:
                measure.remove(note)
                count += 1
            seen.add(key)
    return count


def drop_empty_voices(root):
    """A second voice made only of rests becomes silent space."""
    count = 0
    for measure in root.iter('measure'):
        voices = {}
        for note in measure.findall('note'):
            voices.setdefault((note.findtext('staff'), note.findtext('voice')), []).append(note)
        for (staff, voice), notes in voices.items():
            others = [v for (s, v) in voices if s == staff and v != voice]
            if not others or any(n.find('rest') is None for n in notes):
                continue
            if all(n.find('rest') is not None for v in others for n in voices[staff, v]):
                continue
            for note in notes:
                space = ET.Element('forward')
                ET.SubElement(space, 'duration').text = note.findtext('duration')
                measure[list(measure).index(note)] = space
            count += 1
    return count


def add_meter(root, meter=None):
    """When no time signature is printed (a page from the middle of a song), add a hidden one."""
    if not meter and root.find('.//attributes/time') is not None:
        return ''
    if not meter:
        ends, longs, shorts = Counter(), 0, 0
        notes = load(root).notes
        for bar in {(n.part, n.bar) for n in notes}:
            ends[max(n.onset + n.length for n in notes if (n.part, n.bar) == bar)] += 1
        for n in notes:
            longs += n.length == Fraction(3, 2)
            shorts += n.length == 1
        length = ends.most_common(1)[0][0] if ends else Fraction(4)
        if length % Fraction(3, 2) == 0 and longs > shorts:
            meter = f'{length * 2}/8'
        else:
            meter = f'{length}/4' if length.denominator == 1 else f'{length * 2}/8'
    beats, kind = meter.split('/')
    for part in root.findall('part'):
        for old in part.iter('attributes'):
            for time in old.findall('time'):
                old.remove(time)
        first = part.find('measure')
        attributes = first.find('attributes')
        if attributes is None:
            attributes = ET.Element('attributes')
            first.insert(1 if first.find('print') is not None else 0, attributes)
        at = sum(1 for e in attributes if e.tag in ('footnote', 'level', 'divisions', 'key'))
        time = ET.Element('time', {'print-object': 'no'})
        ET.SubElement(time, 'beats').text = beats
        ET.SubElement(time, 'beat-type').text = kind
        attributes.insert(at, time)
    return meter


def clean_lyrics(root, rules):
    """Drop 'syllables' without any letter, and apply the word rules that the user switched on."""
    words = {r['from']: r['to'] for r in rules if r.get('kind') == 'lyric' and r.get('enabled')}
    dropped = changed = 0
    for note in root.iter('note'):
        for lyric in note.findall('lyric'):
            text = lyric.find('text')
            if text is None or not re.search(r'[^\W\d_]', text.text or ''):
                note.remove(lyric)
                dropped += 1
            elif text.text in words:
                text.text = words[text.text]
                changed += 1
    return dropped, changed


def load_rules(path):
    return json.loads(path.read_text(encoding='utf-8')) if path.exists() else []


def apply_all(root, rules, meter=None):
    """Apply every safe fix; return what was done, in plain words."""
    pitches = lambda: sorted({(n.part, n.bar, n.staff, n.onset, n.length, n.name) for n in load(root).notes if n.step})
    before = pitches()
    done = []
    say = lambda n, text: done.append(f'{text}: {n}') if n else None
    meter = add_meter(root, meter)
    if meter:
        done.append(f'hidden time signature added: {meter} (use --time if this is wrong)')
    say(bracket_voices(root), 'voices bracketed together')
    say(drop_double_heads(root), 'notes written twice, removed')
    say(drop_empty_voices(root), 'extra voices holding only rests, removed')
    dropped, changed = clean_lyrics(root, rules)
    say(dropped, 'specks read as lyrics, removed')
    say(changed, 'lyrics corrected by your rules')
    assert pitches() == before, 'a "safe" fix changed the music'
    return done
