"""Shared helpers: reading/writing .mxl files and turning them into timed notes."""
import os
import re
import shutil
import subprocess
import sys
import zipfile
import xml.etree.ElementTree as ET
from dataclasses import dataclass
from fractions import Fraction
from pathlib import Path


def home():
    """Folder for the user's scores. Never inside a git repository (scores are private)."""
    path = Path(os.environ.get('SCORE_HOME', Path.home() / 'Scores')).expanduser().resolve()
    refuse_repo(path)
    return path


def refuse_repo(path):
    for folder in (path, *path.parents):
        if (folder / '.git').exists():
            sys.exit(f'Stopped: {path} is inside a git repository. Scores must stay private; '
                     'set SCORE_HOME to a folder elsewhere.')


def read_mxl(path):
    path = Path(path)
    if path.suffix.lower() != '.mxl':
        return ET.fromstring(path.read_bytes())
    with zipfile.ZipFile(path) as z:
        name = next(n for n in z.namelist() if n.endswith(('.xml', '.musicxml')) and 'META-INF' not in n)
        return ET.fromstring(z.read(name))


def write_mxl(root, path):
    container = ('<?xml version="1.0"?><container><rootfiles>'
                 '<rootfile full-path="score.xml"/></rootfiles></container>')
    with zipfile.ZipFile(path, 'w', zipfile.ZIP_DEFLATED) as z:
        z.writestr('META-INF/container.xml', container)
        z.writestr('score.xml', ET.tostring(root, encoding='utf-8', xml_declaration=True))


def musescore():
    """Path to MuseScore (3 or 4), or None."""
    if os.environ.get('MUSESCORE'):
        return os.environ['MUSESCORE']
    for name in ('mscore', 'musescore', 'mscore4', 'MuseScore4', 'mscore3', 'musescore3'):
        if shutil.which(name):
            return shutil.which(name)
    for path in ('/Applications/MuseScore 4.app/Contents/MacOS/mscore',
                 '/Applications/MuseScore 3.app/Contents/MacOS/mscore',
                 r'C:\Program Files\MuseScore 4\bin\MuseScore4.exe',
                 r'C:\Program Files\MuseScore 3\bin\MuseScore3.exe'):
        if os.path.exists(path):
            return path
    return None


def convert(src, dst):
    """Convert a file through MuseScore, without any window."""
    exe = musescore()
    if not exe:
        sys.exit('MuseScore was not found. Install it, or set MUSESCORE to its program file.')
    env = dict(os.environ)
    if sys.platform.startswith('linux'):
        env['QT_QPA_PLATFORM'] = 'offscreen'
    done = subprocess.run([exe, '-o', str(dst), str(src)], env=env, timeout=300,
                          stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
    if done.returncode:
        sys.exit(f'MuseScore could not convert {src}:\n' + done.stderr.decode(errors='replace')[-600:])


ALTER = {-2: 'bb', -1: 'b', 0: '', 1: '#', 2: '##'}


@dataclass(eq=False)
class Note:
    part: int
    bar: int  # index from 0
    staff: int
    voice: str
    onset: Fraction
    length: Fraction
    step: str  # '' for a rest
    alter: int
    octave: int
    dots: int
    x: float
    sign: str  # printed accidental
    lyrics: tuple
    fifths: int
    element: object

    @property
    def name(self):
        return f'{self.step}{ALTER.get(self.alter, "?")}{self.octave}' if self.step else 'rest'


@dataclass
class Score:
    notes: list
    bars: list  # printed bar numbers
    parts: list  # names
    staves: list  # number of staves of each part
    clefs: dict  # (part, bar, staff) -> 'G2', 'F4', 'G2-1'...
    lengths: list  # expected length of each bar
    visible: dict  # (part, bar) -> bool
    starts: list  # indexes of bars starting a printed line
    pages: list  # indexes of bars starting a printed page


def load(root):
    score = Score([], [], [], [], {}, [], {}, [0], [0])
    names = {q.get('id'): q.findtext('part-name') or '' for q in root.iter('score-part')}
    for pi, part in enumerate(root.findall('part')):
        score.parts.append(names.get(part.get('id'), ''))
        score.staves.append(max([int(e.text) for e in part.iter('staves')] or [1]))
        divisions, fifths, bar_length, visible, clef = 1, 0, Fraction(4), True, {}
        for bi, measure in enumerate(part.findall('measure')):
            now = last = Fraction(0)
            for e in measure:
                if e.tag == 'print' and pi == 0 and bi:
                    if 'yes' in (e.get('new-system'), e.get('new-page')):
                        score.starts.append(bi)
                    if e.get('new-page') == 'yes':
                        score.pages.append(bi)
                if e.tag == 'print' and 'yes' in (e.get('new-system'), e.get('new-page')):
                    visible = True
                if e.tag == 'attributes':
                    divisions = int(e.findtext('divisions') or divisions)
                    fifths = int(e.findtext('key/fifths') or fifths)
                    if e.find('time/beats') is not None:
                        bar_length = Fraction(4 * sum(map(int, e.findtext('time/beats').split('+'))),
                                              int(e.findtext('time/beat-type')))
                    for c in e.findall('clef'):
                        clef[int(c.get('number', 1))] = (c.findtext('sign', '') + c.findtext('line', '')
                                                         + c.findtext('clef-octave-change', ''))
                    for d in e.findall('staff-details'):
                        visible = d.get('print-object') != 'no'
                length = Fraction(int(float(e.findtext('duration') or 0)), divisions)
                if e.tag == 'backup':
                    now -= length
                elif e.tag == 'forward':
                    now += length
                elif e.tag == 'note' and e.find('grace') is None:
                    chord = e.find('chord') is not None
                    if not chord:
                        last = now
                        now += length
                    score.notes.append(Note(
                        pi, bi, int(e.findtext('staff') or 1), e.findtext('voice') or '1', last, length,
                        e.findtext('pitch/step') or '', int(float(e.findtext('pitch/alter') or 0)),
                        int(e.findtext('pitch/octave') or 0), len(e.findall('dot')),
                        float(e.get('default-x') or -1), e.findtext('accidental') or '',
                        tuple(x.findtext('text') or '' for x in e.findall('lyric')), fifths, e))
            if pi == 0:
                score.bars.append(measure.get('number'))
                score.lengths.append(bar_length)
            score.visible[pi, bi] = visible
            for number, sign in clef.items():
                score.clefs[pi, bi, number] = sign
    return score


WORDS = {Fraction(1, 4): 'a sixteenth', Fraction(1, 2): 'an eighth', Fraction(3, 4): 'a dotted eighth',
         Fraction(1): 'a quarter', Fraction(3, 2): 'a dotted quarter', Fraction(2): 'a half',
         Fraction(3): 'a dotted half', Fraction(4): 'a whole'}


def spoken(length):
    return WORDS.get(length, f'{float(length):g} beats')


def is_piano(name):
    return bool(re.search('piano|organ|keyboard|accomp', name, re.I))
