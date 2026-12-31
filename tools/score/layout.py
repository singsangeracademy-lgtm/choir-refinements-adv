"""Draw a score like the printed one: same staves on each line, measures per line and lines per page."""
import re
import xml.etree.ElementTree as ET
from pathlib import Path

from common import convert, load, musescore, read_mxl

MARK = 'KEEPSTAFF'
# Room between syllables, and lines spread evenly down the page
ROOMY = ('<maxSystemDistance>44</maxSystemDistance><lyricsMinDistance>0.7</lyricsMinDistance>'
         '<minNoteDistance>0.5</minNoteDistance><measureSpacing>1.3</measureSpacing>')


def with_layout(root, model):
    """Put the line breaks, page breaks and hidden staves of the model into the score."""
    parts, wanted = root.findall('part'), load(model)
    if len(parts) != len(wanted.parts) or len(parts[0].findall('measure')) != len(wanted.bars):
        return False
    for pi, part in enumerate(parts):
        shown = None
        for bi, measure in enumerate(part.findall('measure')):
            old = measure.find('print')
            if old is not None:
                measure.remove(old)
            for attributes in measure.findall('attributes'):
                for details in attributes.findall('staff-details'):
                    attributes.remove(details)
            if bi in wanted.starts and bi:
                kind = 'new-page' if bi in wanted.pages else 'new-system'
                measure.insert(0, ET.Element('print', {kind: 'yes'}))
            if bi in wanted.starts and wanted.visible[pi, bi] != shown:
                shown = wanted.visible[pi, bi]
                attributes = measure.find('attributes')
                if attributes is None:
                    attributes = ET.Element('attributes')
                    measure.insert(1 if measure.find('print') is not None else 0, attributes)
                before = ('footnote', 'level', 'divisions', 'key', 'time', 'staves', 'part-symbol', 'instruments', 'clef')
                attributes.insert(sum(e.tag in before for e in attributes),
                                  ET.Element('staff-details', {'print-object': 'yes' if shown else 'no'}))
    return True


def sheet(source, folder, model=None):
    """Build a MuseScore file laid out like the print; return its path."""
    folder, root = Path(folder), read_mxl(source)
    followed = with_layout(root, model if model is not None else read_mxl(source))
    score = load(root)
    for pi, part in enumerate(root.findall('part')):
        for bi, measure in enumerate(part.findall('measure')):
            first = measure.find('note')
            if first is None or not score.visible[pi, bi]:
                continue
            for staff in range(1, score.staves[pi] + 1):  # invisible text keeps printed-but-empty staves
                d = ET.Element('direction')
                ET.SubElement(ET.SubElement(d, 'direction-type'), 'words').text = MARK
                if score.staves[pi] > 1:
                    ET.SubElement(d, 'staff').text = str(staff)
                measure.insert(list(measure).index(first), d)
    plain, target = folder / 'layout.musicxml', folder / 'layout.mscx'
    ET.ElementTree(root).write(plain, encoding='utf-8', xml_declaration=True)
    convert(plain, target)
    text = target.read_text(encoding='utf-8')
    text = text.replace('<Style>', '<Style><hideEmptyStaves>1</hideEmptyStaves>'
                        '<dontHideStavesInFirstSystem>0</dontHideStavesInFirstSystem>'
                        '<dontHidStavesInFirstSystm>0</dontHidStavesInFirstSystm>', 1)
    text = re.sub(r'<(StaffText|SystemText)>((?:(?!</\1>).)*?' + MARK + ')', r'<\1><visible>0</visible>\2', text, flags=re.S)
    target.write_text(text, encoding='utf-8')
    if not followed:
        return target
    wanted = lines(score)
    size = re.search(r'<Spatium>([\d.]+)', text)
    if not size:
        return target
    for scale in range(100, 58, -4):
        for tight in (False, True):
            spaces = ('<minSystemDistance>6</minSystemDistance><staffDistance>5</staffDistance>'
                      '<akkoladeDistance>5.5</akkoladeDistance><staffUpperBorder>4</staffUpperBorder>'
                      '<staffLowerBorder>4</staffLowerBorder>') if tight else ''
            trial = re.sub(r'<Spatium>[\d.]+', f'<Spatium>{float(size[1]) * scale / 100:.5f}', text)
            trial = trial.replace('<Style>', '<Style>' + ROOMY + spaces, 1)
            target.write_text(trial, encoding='utf-8')
            convert(target, folder / 'layout.mpos')
            if drawn_lines(folder / 'layout.mpos') == wanted:
                return target
    print('  (the page layout differs a little from the print)')
    return target


def lines(score):
    """Measures per line, page by page."""
    ends = score.starts[1:] + [len(score.bars)]
    pages = []
    for a, b in zip(score.starts, ends):
        if a in score.pages:
            pages.append([])
        pages[-1].append(b - a)
    return pages


def drawn_lines(mpos):
    pages = {}
    for e in ET.parse(mpos).getroot().find('elements'):
        rows = pages.setdefault(int(e.get('page')), {})
        y = round(float(e.get('y')))
        rows[y] = rows.get(y, 0) + 1
    return [list(rows.values()) for _, rows in sorted(pages.items())]
