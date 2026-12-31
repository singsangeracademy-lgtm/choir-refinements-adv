"""Find measures that deserve a look: beats, ranges and accidentals."""
from collections import defaultdict
from dataclasses import dataclass, field

from music21 import key, pitch

from common import is_piano, spoken

# Generous limits, as lowest and highest notes
RANGES = {'soprano': ('B3', 'C6'), 'alto': ('E3', 'F5'), 'tenor': ('B2', 'C5'), 'bari': ('E2', 'G4'),
          'bass': ('D2', 'F4'), 'G2': ('E3', 'C6'), 'G2-1': ('B2', 'C5'), 'F4': ('D2', 'G4'),
          'piano': ('A0', 'C8')}


@dataclass
class Flag:
    bar: int
    part: int
    staff: int
    kind: str  # beats, range, accidental
    problem: str
    missing: object = 0  # beats still missing (negative: too many)
    voice: str = ''
    notes: list = field(default_factory=list)
    advice: list = field(default_factory=list)
    quiet: bool = False  # the picture shows that nothing is wrong


def check_beats(score):
    voices = defaultdict(list)
    for n in score.notes:
        voices[n.part, n.bar, n.staff, n.voice].append(n)
    staves = defaultdict(dict)
    for (part, bar, staff, voice), notes in voices.items():
        staves[part, bar, staff][voice] = notes
    flags = []
    for (part, bar, staff), found in sorted(staves.items(), key=lambda i: i[0]):
        if not score.visible[part, bar]:
            continue
        full = score.lengths[bar]
        if all(not n.step for notes in found.values() for n in notes) and len(found) == 1:
            continue  # a bar of rest
        # Time covered by a note or a rest, all voices of the staff together
        spans = sorted((n.onset, n.onset + n.length) for notes in found.values() for n in notes)
        covered, reach = 0, 0
        for a, b in spans:
            covered += max(0, b - max(a, reach))
            reach = max(reach, b)
        longest = max(found, key=lambda v: max(n.onset + n.length for n in found[v]))
        gaps, end = [], 0
        for a, b in spans:
            if a > end:
                gaps.append((end, a - end))
            end = max(end, b)
        if reach > full:
            advice = [f'nothing sounds for {spoken(g)} at beat {float(at) + 1:g}, so the notes after it start too late'
                      for at, g in gaps]
            flags.append(Flag(bar, part, staff, 'beats', f'too long by {spoken(reach - full)}',
                              full - reach, longest, found[longest], advice))
        elif covered < full:
            flags.append(Flag(bar, part, staff, 'beats', f'too short by {spoken(full - covered)}',
                              full - covered, longest, found[longest]))
    short = defaultdict(list)
    for f in flags:
        if f.missing > 0:
            short[f.bar].append(f)
    for bar in (0, len(score.bars) - 1):  # pickup, and its complement
        shown = {(n.part, n.staff) for n in score.notes if n.bar == bar and score.visible[n.part, bar]}
        if len(short[bar]) == len(shown) and len({f.missing for f in short[bar]}) == 1:
            for f in short[bar]:
                f.advice.append('every staff is short by the same amount, so this is probably a pickup bar')
                f.quiet = True
    return flags


def check_alignment(score, flags):
    """Notes printed one above the other must start together."""
    known = {(f.part, f.bar, f.staff) for f in flags}
    bars, found = defaultdict(list), []
    for n in score.notes:
        if n.step and n.x >= 0 and score.visible[n.part, n.bar]:
            bars[n.bar].append(n)
    for bar, notes in bars.items():
        for i, a in enumerate(notes):
            for b in notes[i + 1:]:
                if abs(a.x - b.x) > 4 or a.onset == b.onset:
                    continue
                spots = [(n.part, bar, n.staff) for n in (a, b)]
                if any(s in known for s in spots):
                    continue
                known.update(spots)
                found.append(Flag(bar, a.part, a.staff, 'timing', f'{a.name} and {b.name} are printed together '
                                  f'but start on beats {float(a.onset) + 1:g} and {float(b.onset) + 1:g}', notes=[a, b]))
    return found


def limits(score, note):
    name = score.parts[note.part]
    if is_piano(name):
        return RANGES['piano']
    clef = score.clefs.get((note.part, note.bar, note.staff), 'G2')
    for word in ('soprano', 'alto', 'tenor', 'bari', 'bass'):
        if word in name.lower():
            return RANGES[word]
    return RANGES.get(clef, RANGES['piano'])


def check_ranges(score):
    flags = []
    for n in score.notes:
        if not n.step or not score.visible[n.part, n.bar]:
            continue
        low, high = limits(score, n)
        midi = pitch.Pitch(n.name.replace('b', '-')).midi
        if not pitch.Pitch(low).midi <= midi <= pitch.Pitch(high).midi:
            flags.append(Flag(n.bar, n.part, n.staff, 'range',
                              f'{n.name} is outside the usual range ({low} to {high})', notes=[n],
                              advice=['check the clef and the ledger lines; it may be an octave off']))
    return flags


def in_key(note):
    altered = {p.step: int(p.alter) for p in key.KeySignature(note.fifths).alteredPitches}
    return note.alter == altered.get(note.step, 0)


ODD = {('C', -1): 'B', ('F', -1): 'E', ('E', 1): 'F', ('B', 1): 'C'}


def check_accidentals(score):
    flags, pitched = [], defaultdict(list)
    for n in score.notes:
        if n.step and score.visible[n.part, n.bar]:
            pitched[n.bar].append(n)
    for bar, notes in pitched.items():
        seen = set()
        for n in notes:
            if (abs(n.alter) == 2 or (n.step, n.alter) in ODD) and not in_key(n) and (n.part, n.name) not in seen:
                seen.add((n.part, n.name))
                same = ODD.get((n.step, n.alter))
                flags.append(Flag(bar, n.part, n.staff, 'accidental', f'{n.name} is an unusual spelling'
                                  + (f' (sounds like {same})' if same else ''), notes=[n]))
        for i, a in enumerate(notes):
            for b in notes[i + 1:]:
                together = a.onset < b.onset + b.length and b.onset < a.onset + a.length
                if a.step != b.step or a.alter == b.alter or not together:
                    continue
                # The note without a printed sign is the likely mistake
                odd, other = (a, b) if (b.sign and not a.sign) else (b, a)
                if frozenset((odd.name, other.name)) in seen:
                    continue
                seen.add(frozenset((odd.name, other.name)))
                hint = [f'{other.name} has a printed sign; {odd.name} may need the same one'] if other.sign else []
                flags.append(Flag(bar, odd.part, odd.staff, 'accidental',
                                  f'{odd.name} sounds against {other.name}', notes=[odd, other], advice=hint))
    return flags


def check_all(score):
    flags = check_beats(score)
    flags += check_alignment(score, flags) + check_ranges(score) + check_accidentals(score)
    return sorted(flags, key=lambda f: (f.bar, f.part, f.staff))
