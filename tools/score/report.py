"""The short report: each flagged measure, as printed and as read, with a suggestion."""
import base64
import html
import io
import tempfile
import xml.etree.ElementTree as ET
from collections import defaultdict
from pathlib import Path

from PIL import Image

from common import convert, musescore

CSS = '''body{font:16px/1.45 system-ui,sans-serif;max-width:46rem;margin:0 auto;padding:16px;color:#1c1c1c;background:#fff}
h1{font-size:1.4rem}h2{font-size:1.1rem;margin:2rem 0 .3rem}ul{padding-left:1.2rem;margin:.3rem 0}
.tip{color:#0a5c36}.pair{display:flex;gap:10px;flex-wrap:wrap}figure{margin:.4rem 0;flex:1 1 260px}
img{width:100%;border:1px solid #ccc}figcaption{font-size:.85rem;color:#555}'''


def png(image):
    data = io.BytesIO()
    image.convert('L').save(data, 'PNG', optimize=True)
    return 'data:image/png;base64,' + base64.b64encode(data.getvalue()).decode()


def drawn_bars(source, bars, layout):
    """The same measures as our file draws them. Optional: the report is still useful without."""
    if not musescore():
        return {}
    try:
        with tempfile.TemporaryDirectory() as folder:
            folder = Path(folder)
            sheet = layout(source, folder)
            convert(sheet, folder / 'm.mpos')
            convert(sheet, folder / 'p.png')
            pages = sorted(folder.glob('p*.png'), key=lambda p: int(p.stem.split('-')[-1]))
            boxes = [e for e in ET.parse(folder / 'm.mpos').getroot().find('elements')]
            root = ET.parse(folder / 'm.mpos').getroot()
            result = {}
            for bar in bars:
                e = boxes[bar]
                image = Image.open(pages[int(e.get('page'))])
                if image.mode in ('RGBA', 'LA'):
                    white = Image.new('RGBA', image.size, 'white')
                    image = Image.alpha_composite(white, image.convert('RGBA'))
                x, y, w, h = (float(e.get(k)) for k in ('x', 'y', 'sx', 'sy'))
                k = 1 / 12  # positions are counted in twelfths of a pixel
                box = [int(x * k) - 15, int(y * k) - 90, int((x + w) * k) + 15, int((y + h) * k) + 90]
                result[bar] = image.crop((max(0, box[0]), max(0, box[1]), min(image.width, box[2]), min(image.height, box[3])))
            return result
    except (SystemExit, Exception) as error:  # noqa: B014 - pictures are a bonus
        print('  (no "as read" pictures:', str(error).splitlines()[0] if str(error) else type(error).__name__, ')')
        return {}


def staff_name(score, flag):
    name = score.parts[flag.part] or f'Part {flag.part + 1}'
    if score.parts.count(name) > 1:
        name += f' {[i for i, p in enumerate(score.parts) if p == name].index(flag.part) + 1}'
    if score.staves[flag.part] > 1:
        name += {1: ', upper staff', 2: ', lower staff'}.get(flag.staff, f', staff {flag.staff}')
    return name


def write(path, title, score, flags, places, fixed, layout, source):
    bars = defaultdict(list)
    for f in flags:
        if not f.quiet:
            bars[f.bar].append(f)
    drawn = drawn_bars(source, list(bars), layout)
    esc = html.escape
    out = [f'<!DOCTYPE html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width">'
           f'<title>{esc(title)}</title><style>{CSS}</style><h1>{esc(title)}</h1>',
           f'<p><b>{len(bars)} of {len(score.bars)} measures to check.</b> Nothing below has been changed: '
           'these are suggestions.</p>']
    if fixed:
        out.append('<p>Already fixed: ' + esc('; '.join(fixed)) + '.</p>')
    for bar, found in sorted(bars.items()):
        place = places[bar] if places else None
        out.append(f'<h2>Measure {esc(score.bars[bar])}' + (f' (page {place.number})' if place else '') + '</h2><ul>')
        for f in found:
            tips = '; '.join(f.advice) or 'compare the two pictures'
            out.append(f'<li>{esc(staff_name(score, f))}: {esc(f.problem)}. <span class="tip">{esc(tips)}.</span></li>')
        out.append('</ul><div class="pair">')
        if place:
            out.append(f'<figure><img alt="Measure {esc(score.bars[bar])} as printed" src="{png(place.crop())}">'
                       '<figcaption>As printed</figcaption></figure>')
        if bar in drawn:
            out.append(f'<figure><img alt="Measure {esc(score.bars[bar])} as read" src="{png(drawn[bar])}">'
                       '<figcaption>As read</figcaption></figure>')
        out.append('</div>')
    path.write_text('\n'.join(out), encoding='utf-8')
    return len(bars)
