"""Look at the printed page around a flagged measure, using the positions saved in the .omr file."""
import io
import zipfile
import xml.etree.ElementTree as ET
from collections import defaultdict
from fractions import Fraction

import numpy as np
from PIL import Image

from common import spoken

# Symbols already read by Audiveris (large curves such as slurs are left out)
KNOWN = ('head', 'rest', 'stem', 'augmentation-dot', 'flag', 'small-flag', 'alter', 'clef', 'key-alter', 'ledger',
         'beam', 'small-beam', 'beam-hook', 'articulation', 'dynamics', 'barline', 'lyric-item', 'word', 'fermata',
         'time-whole', 'time-number', 'arpeggiato', 'ornament', 'tuplet', 'staff-barline', 'bracket', 'brace')


class Page:
    def __init__(self, archive, name):
        self.image = np.array(Image.open(io.BytesIO(archive.read(f'{name}/BINARY.png'))).convert('L')) < 128
        root = ET.fromstring(archive.read(f'{name}/{name}.xml'))
        self.unit = float(root.find('.//scale/interline').get('main'))
        self.thick = float(root.find('.//scale/line').get('max'))
        self.boxes = defaultdict(list)
        for tag in KNOWN:
            for e in root.iter(tag):
                b = e.find('bounds')
                if b is not None:
                    x, y, w, h = (float(b.get(k)) for k in 'xywh')
                    self.boxes[tag].append((x, y, x + w, y + h))
        self.systems = [System(self, s) for s in root.iter('system')]


class System:
    def __init__(self, page, element):
        self.page = page
        self.stacks = [(int(s.get('left')), int(s.get('right'))) for s in element.iter('stack')]
        self.parts = []
        for part in element.findall('part'):
            self.parts.append([[[(float(p.get('x')), float(p.get('y'))) for p in line.iter('point')]
                                for line in staff.find('lines')] for staff in part.findall('staff')])

    def line_y(self, part, staff, line, x):
        points = self.parts[part][staff - 1][line]
        return float(np.interp(x, [p[0] for p in points], [p[1] for p in points]))


class Place:
    """One measure on the page."""

    def __init__(self, system, stack, page_number):
        self.system, self.page, self.number = system, system.page, page_number
        self.left, self.right = system.stacks[stack]

    def crop(self):
        """Whole height of the printed line, for this measure."""
        ys = [p[1] for part in self.system.parts for staff in part for line in staff for p in line]
        u = self.page.unit
        top, bottom = max(0, int(min(ys) - 5 * u)), int(max(ys) + 5 * u)
        left, right = max(0, int(self.left - u)), int(self.right + u)
        return Image.fromarray(np.where(self.page.image[top:bottom, left:right], 0, 255).astype('uint8'))

    def unread(self, part, staff):
        """Printed shapes on this staff which Audiveris did not read: (kind, x, y) of dots, rests and signs."""
        page, u = self.page, self.page.unit
        mid = (self.left + self.right) / 2
        top = int(max(0, self.system.line_y(part, staff, 0, mid) - 2.5 * u))
        bottom = int(self.system.line_y(part, staff, -1, mid) + 2.5 * u)
        ink = page.image[top:bottom, self.left:self.right].copy()
        for tag, boxes in page.boxes.items():
            pad = 1 if tag in ('head', 'augmentation-dot') else 2
            for x1, y1, x2, y2 in boxes:
                if x2 > self.left and x1 < self.right and y2 > top and y1 < bottom:
                    ink[max(0, int(y1 - top - pad)):max(0, int(y2 - top + pad)),
                        max(0, int(x1 - self.left - pad)):max(0, int(x2 - self.left + pad))] = False
        for col in range(ink.shape[1]):  # rub out the staff lines, but not what crosses them
            for line in range(len(self.system.parts[part][staff - 1])):
                y = int(round(self.system.line_y(part, staff, line, self.left + col))) - top
                a = b = min(max(y, 0), ink.shape[0] - 1)
                while a > 0 and ink[a - 1, col]:
                    a -= 1
                while b < ink.shape[0] - 1 and ink[b + 1, col]:
                    b += 1
                if b - a + 1 <= self.page.thick + 2:
                    ink[a:b + 1, col] = False
        found = []
        for x1, y1, x2, y2, area in shapes(ink):
            w, h = (x2 - x1 + 1) / u, (y2 - y1 + 1) / u
            at = (self.left + (x1 + x2) / 2, top + (y1 + y2) / 2)
            fill = area / ((x2 - x1 + 1) * (y2 - y1 + 1))
            if .25 <= w <= .7 and .25 <= h <= .7 and fill > .6:
                found.append(('dot', *at))
            elif .6 <= w <= 1.5 and 2.3 <= h <= 3.6:
                found.append(('tall', *at))  # quarter rest, or an accidental
            elif .6 <= w <= 1.4 and 1.4 <= h < 2.3:
                found.append(('short', *at))  # eighth rest
        return found


def shapes(ink):
    """Connected shapes: x1, y1, x2, y2, area."""
    todo = set(zip(*(a.tolist() for a in np.nonzero(ink))))
    while todo:
        stack, box, area = [todo.pop()], None, 0
        while stack:
            y, x = stack.pop()
            area += 1
            box = (x, y, x, y) if box is None else (min(box[0], x), min(box[1], y), max(box[2], x), max(box[3], y))
            for dy in (-1, 0, 1):
                for dx in (-1, 0, 1):
                    if (y + dy, x + dx) in todo:
                        todo.remove((y + dy, x + dx))
                        stack.append((y + dy, x + dx))
        yield (*box, area)


def places(omr):
    """Every measure of the book, in playing order."""
    result = []
    with zipfile.ZipFile(omr) as z:
        names = sorted({n.split('/')[0] for n in z.namelist() if n.startswith('sheet#')}, key=lambda n: int(n[6:]))
        for name in names:
            if f'{name}/BINARY.png' not in z.namelist():
                continue
            page = Page(z, name)
            for system in page.systems:
                result += [Place(system, i, int(name[6:])) for i in range(len(system.stacks))]
    return result


def compare(flag, score, place):
    """Add suggestions to the flag, from what is really printed there."""
    shown = [p for p in range(len(score.parts)) if score.visible[p, flag.bar]]
    if flag.part not in shown or shown.index(flag.part) >= len(place.system.parts):
        return
    row, u = shown.index(flag.part), place.page.unit
    if flag.staff > len(place.system.parts[row]):
        return
    unread = place.unread(row, flag.staff)
    where = lambda x: f'{round(100 * (x - place.left) / (place.right - place.left))}% across the bar'
    head = lambda n: (place.left + n.x * u / 10 + .6 * u, note_y(place, row, score, n))

    if flag.kind == 'accidental':
        n = flag.notes[0]
        x, y = head(n)
        if any(k == 'tall' and .4 * u < x - sx < 2.6 * u and abs(sy - y) < 1.2 * u for k, sx, sy in unread):
            flag.advice.insert(0, f'there is an unread sign printed just before {n.name}')
        return
    if flag.kind != 'beats' or flag.quiet:
        return
    if flag.missing > 0:
        dotted = []
        for n in flag.notes:  # a dot right after a note
            if n.step and not n.dots and n.x >= 0:
                x, y = head(n)
                if any(k == 'dot' and .7 * u < sx - x < 2.2 * u and abs(sy - y) < .8 * u for k, sx, sy in unread):
                    dotted.append(n.name)
        if dotted:
            flag.advice.append(f'a dot is printed after {", ".join(dict.fromkeys(dotted))}, and it was not read')
        for kind, x, y in unread:
            if kind in ('tall', 'short') and flag.missing >= (1 if kind == 'tall' else Fraction(1, 2)) \
                    and .08 < (x - place.left) / (place.right - place.left) < .94 and not near_head(place, x, y):
                rest = 'a quarter rest' if kind == 'tall' else 'an eighth rest'
                flag.advice.append(f'looks like {rest} is printed at {where(x)}, and it was not read')
        if not flag.advice:
            fits = [n for n in flag.notes if n.step and not n.dots and n.length / 2 == flag.missing]
            names = list(dict.fromkeys(n.name for n in fits))
            if len({n.onset for n in fits}) == 1:
                flag.advice.append(f'a dot on {" and ".join(names)} would make the bar add up')
            elif not unread and not any(n.onset == 0 for n in score.notes
                                        if (n.part, n.bar, n.staff) == (flag.part, flag.bar, flag.staff)):
                flag.advice.append('nothing is printed in the empty part of the bar, so it is probably right')
                flag.quiet = True
    else:
        extra = -flag.missing
        if any(n.length == extra and not n.step for n in flag.notes):
            flag.advice.append(f'an extra rest ({spoken(extra)}) may have been read')


def near_head(place, x, y):
    """An accidental stands just before a note head; a rest does not."""
    u = place.page.unit
    return any(0 < x1 - x < 1.8 * u and abs((y1 + y2) / 2 - y) < .9 * u for x1, y1, _, y2 in place.page.boxes['head'])


def note_y(place, row, score, note):
    clef = score.clefs.get((note.part, note.bar, note.staff), 'G2')
    top = {'G': 7 * 5 + 3, 'F': 7 * 3 + 5}.get(clef[:1], 7 * 4 + 5)  # F5, A3, C-clef guess
    if clef.endswith('-1'):
        top -= 7
    steps = top - (note.octave * 7 + 'CDEFGAB'.index(note.step))
    x = place.left + note.x * place.page.unit / 10
    return place.system.line_y(row, note.staff, 0, x) + steps * place.page.unit / 2
