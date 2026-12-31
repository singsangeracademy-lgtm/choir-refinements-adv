"""Run with: python3 -m unittest (from this folder). Uses made-up notes only."""
import copy
import json
import os
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

import checks
import common
import finish
import fixes


def note(name, length, x=0, chord=False, dots=0, sign='', lyric='', voice=1):
    alter = {'#': 1, 'b': -1}.get(name[1:2], 0)
    pitch = (f'<pitch><step>{name[0]}</step><alter>{alter}</alter><octave>{name[-1]}</octave></pitch>'
             if name != 'rest' else '<rest/>')
    return (f'<note default-x="{x}">{"<chord/>" if chord else ""}{pitch}<duration>{length}</duration>'
            f'<voice>{voice}</voice>{"<dot/>" * dots}'
            + (f'<accidental>{sign}</accidental>' if sign else '')
            + (f'<lyric><text>{lyric}</text></lyric>' if lyric else '') + '</note>')


def score(*bars, time='<time><beats>4</beats><beat-type>4</beat-type></time>', second=None):
    """One or two voices; a quarter note lasts 2."""
    head = f'<attributes><divisions>2</divisions><key><fifths>0</fifths></key>{time}<clef><sign>G</sign><line>2</line></clef></attributes>'
    part = lambda i, content: f'<part id="P{i}">' + ''.join(
        f'<measure number="{k}">{head if k == 1 else ""}{b}</measure>' for k, b in enumerate(content, 1)) + '</part>'
    names = '<score-part id="P1"><part-name>Voice</part-name></score-part>'
    parts = part(1, bars)
    if second:
        names += '<score-part id="P2"><part-name>Voice</part-name></score-part>'
        parts += part(2, second)
    return ET.fromstring(f'<score-partwise><part-list>{names}</part-list>{parts}</score-partwise>')


FULL = ''.join(note('G4', 2, 20 * i) for i in range(4))


class Checks(unittest.TestCase):
    def kinds(self, root):
        return [(f.bar + 1, f.kind) for f in checks.check_all(common.load(root))]

    def test_good_measures_are_not_flagged(self):
        self.assertEqual([], self.kinds(score(FULL, FULL, FULL)))

    def test_beats(self):
        short, long = FULL[:FULL.rindex('<note')], FULL + note('A4', 1)
        self.assertEqual([(2, 'beats'), (3, 'beats')], self.kinds(score(FULL, short, long, FULL)))

    def test_pickup_is_quiet(self):
        flags = checks.check_all(common.load(score(note('G4', 2), FULL)))
        self.assertTrue(flags and all(f.quiet for f in flags))

    def test_range(self):
        self.assertEqual([(1, 'range')], self.kinds(score(note('G7', 8), FULL)))

    def test_clash_blames_the_note_without_a_sign(self):
        flags = checks.check_all(common.load(score(note('C5', 8, sign='natural'), second=[note('C#4', 8)])))
        self.assertEqual(['accidental'], [f.kind for f in flags])
        self.assertEqual(1, flags[0].part)

    def test_odd_spelling(self):
        self.assertEqual([(1, 'accidental')], self.kinds(score(note('Fb4', 8))))

    def test_notes_printed_together_start_together(self):
        late = '<note default-x="0"><rest/><duration>2</duration><voice>1</voice></note>' + note('E4', 6, 40)
        early = note('G4', 1, 0) + note('G4', 7, 40)
        self.assertEqual([(1, 'timing')], self.kinds(score(late, second=[early])))


class Fixes(unittest.TestCase):
    def test_safe_fixes(self):
        root = score(note('G4', 8, lyric='teh') + note('G4', 8, chord=True), FULL, second=[note('E4', 8, lyric='|'), FULL])
        fixes.apply_all(root, [{'kind': 'lyric', 'from': 'teh', 'to': 'the', 'enabled': True}])
        self.assertEqual(['the'], [t.text for t in root.iter('text')])
        self.assertEqual(1, len(root.findall('part')[0].find('measure').findall('note')))
        self.assertEqual('bracket', root.findtext('.//group-symbol'))

    def test_rule_waits_for_the_user(self):
        root = score(note('G4', 8, lyric='teh'))
        fixes.apply_all(root, [{'kind': 'lyric', 'from': 'teh', 'to': 'the', 'enabled': False}])
        self.assertEqual('teh', root.findtext('.//text'))

    def test_meter_is_added_when_missing(self):
        dotted = note('G4', 3, dots=1) * 2
        self.assertEqual('6/8', fixes.add_meter(score(dotted, dotted, time='')))
        self.assertEqual('3/4', fixes.add_meter(score(note('G4', 2) * 3, time='')))
        self.assertEqual('', fixes.add_meter(score(FULL)))


class Finish(unittest.TestCase):
    def test_changes(self):
        old = score(note('G4', 2, lyric='teh') + note('A4', 2) + note('B4', 2) + note('C5', 2))
        new = copy.deepcopy(old)
        notes = list(new.iter('note'))
        notes[0].find('lyric/text').text = 'the'
        notes[1].find('pitch/alter').text = '-1'
        notes[3].find('duration').text = '3'
        self.assertEqual(['accidental', 'dot added', 'lyric'], sorted(c[0] for c in finish.changes(old, new)))
        self.assertEqual([], finish.changes(old, old))

    def test_repeats_become_a_rule_that_is_off(self):
        with tempfile.TemporaryDirectory() as folder:
            home, word = Path(folder), ('lyric', '1', 'Voice', 'teh', 'the')
            self.assertEqual([], finish.learn(home, 'one', [word, word])[0])
            self.assertEqual([], finish.learn(home, 'one', [word, word])[0])  # finished again, not counted twice
            self.assertEqual(1, len(finish.learn(home, 'two', [word])[0]))
            self.assertFalse(json.loads((home / 'rules.json').read_text())[0]['enabled'])


class Privacy(unittest.TestCase):
    def test_scores_never_go_in_a_repository(self):
        with tempfile.TemporaryDirectory() as folder:
            (Path(folder) / '.git').mkdir()
            old, os.environ['SCORE_HOME'] = os.environ.get('SCORE_HOME'), folder + '/scores'
            try:
                with self.assertRaises(SystemExit):
                    common.home()
            finally:
                os.environ.pop('SCORE_HOME') if old is None else os.environ.update(SCORE_HOME=old)


if __name__ == '__main__':
    unittest.main()
