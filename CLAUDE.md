# Choir score project (Audiveris fork)

Turns printed choral PDFs into MusicXML, MIDI and PDF. Audiveris reads the page, scripts flag doubtful
measures, and a person or Claude corrects them against the print.

## Rules

- **Never read whole MusicXML files into context.** Use scripts to inspect them and report only the relevant
  measures. The same goes for `.mxl` and `.omr` contents.
- **This repo is public.** Never commit the user's PDFs or anything made from them: images, MusicXML, MIDI,
  `.omr`, lyrics, or test data. Keep titles and lyrics out of commits and pull requests. Scores live in
  `~/Scores` (or `SCORE_HOME`), outside any git repository.
- Fix one problem at a time and retest every score after each fix.
- Open one pull request per fix. Never merge without asking the user.
- Keep updates short: the user reads them on a phone.

## Workflow

1. `score scan file.pdf` reads the PDF, keeps the raw `.mxl` untouched, applies safe fixes and writes a report.
2. Compare the measures with the printed page and correct them. The report misses some errors and does not
   check lyrics, so a corrected copy needs every measure checked.
3. Save the corrected file under a new name.
4. `score finish file.mscz` exports the final `.mxl`, `.mid` and `.pdf`, and logs the corrections.

## Correction rules

- The printed page decides. List anything unreadable for the user instead of guessing silently.
- Automatic fixes must never change a pitch or rhythm. Anything else is a suggestion in the report.
- Every measure must add up to its time signature (pickup measures excepted).
- Match syllables to notes; ties and slurs hold a syllable.
- Keep voices bracketed together, apart from the piano brace. Follow each voice when parts share a staff, then split.
- In PDFs, show only the staves printed on each line, and match the print's measures per line and lines per page.
- A word corrected the same way 3 times becomes a rule in `rules.json`, off until the user enables it.
- Use music21 for analysis only. Saving through it can crash or add rests, so edit the MusicXML directly.

## Commands

Run from the repo root. Needs Java 25, Tesseract language data (`TESSDATA_PREFIX`) and MuseScore.

```sh
./gradlew :app:installDist                      # build Audiveris
./gradlew :app:test                             # Java tests
./gradlew :app:test --tests '*DotFactoryTest'   # one test class
app/build/install/app/bin/Audiveris -batch -transcribe -export -output DIR -- file.pdf

pip install -r tools/score/requirements.txt
tools/score/score scan file.pdf                 # options: --pages 3-8 --time 6/8 --again --no-open
tools/score/score finish file.mscz
(cd tools/score && python3 -m unittest)         # tests of the score tool
```

If the build cannot download `jai-core`, apply pull request 1 first: `git fetch origin claude/remove-jai-core && git cherry-pick -n FETCH_HEAD`. Leave that change out of other pull requests.

## Folders

| Path | Contents |
|---|---|
| `app/src/main/java/org/audiveris/omr/` | Recognition code; page steps are in `sheet/` |
| `app/src/test/java/` | Java tests |
| `tools/score/` | The `score` command (pull request 13): `checks.py`, `fixes.py`, `picture.py`, `report.py`, `layout.py`, `finish.py` |
| `~/Scores/NAME/raw/` | Untouched Audiveris output |
| `~/Scores/NAME/` | `NAME-clean.mxl` and `NAME-report.html` |
| `~/Scores/NAME/final/` | Final `.mxl`, `.mid` and `.pdf` |
| `~/Scores/` | `corrections.jsonl` (log) and `rules.json` |

Java sources use CRLF line endings; keep them. The `claude/all-fixes` branch holds the open fixes together,
except the `jai-core` removal and page-skipping ones.
