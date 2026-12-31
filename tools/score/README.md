# score: printed music to MusicXML, MIDI and PDF

    score scan file.pdf       # read, clean, report, open in MuseScore
    score finish file.mscz    # export the proofread file, learn from the changes

**scan** runs Audiveris, keeps its file untouched in `raw/`, and writes `NAME-clean.mxl` with safe fixes only (nothing
that changes a pitch or a rhythm). `NAME-report.html` shows each doubtful measure as printed and as read: beats that
do not add up, notes that start at the wrong time, notes out of range, odd accidentals. It suggests, but changes nothing.

**finish** takes your corrected file (save it under another name) and writes the final `.mxl`, `.mid` and `.pdf` in
`final/`, laid out like the print. Every correction is added to `corrections.jsonl`. A word corrected the same way
3 times is added to `rules.json`, switched off; set `"enabled": true` to have the next scans fix it.

Options: `--pages 3-8`, `--time 6/8` (when no time signature is printed), `--again`, `--no-open`.

## Setup

- Python 3.10+, then `pip install -r requirements.txt`
- MuseScore 3 or 4 (set `MUSESCORE` if it is not found)
- Java 25 and Tesseract language data, to build and run Audiveris (or set `AUDIVERIS` to an installed one)

Scores are kept in `~/Scores` (or `SCORE_HOME`), never inside a git repository.

## Limits

- Wrong words in the lyrics are not flagged, only fixed by your rules.
- A measure that adds up but holds a wrong note is not flagged, unless it clashes or is out of range.
- The report needs one saved measure per printed measure; otherwise it has no pictures of the print.

Tests: `python3 -m unittest`
