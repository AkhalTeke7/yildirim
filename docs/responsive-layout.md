# Responsive layout: the shape holds when the window changes

**Status: implemented** on both surfaces — the phone's chart card and the
dashboard's stylesheets.

The complaint this answers:

> برنامه و وب رو از نظر ریسپانسبیلیتی بررسی کن تا در گوشی دیگه شکلش عوض نشه و
> مقادیر استایل و ارتفاع و عرض یه عدد ثابت نباشن چون وقتی یکم صفحه بزرگتر بشه
> همه چیز به هم میریزه

Two things had to be true afterwards:

1. the layout keeps its shape on the phone, and
2. a size is not a single fixed constant — a bigger window is followed, not
   overflowed.

## The rule

**A layout box is proportional; a pixel is only a bound.**

That is the whole design decision. `height: 420px` is a drawing that was measured
once, on one screen. `height: clamp(240px, 52vh, 520px)` says the same thing as a
range: it grows with the window and stops where it would start to look wrong.
The numbers that used to be the only value are still in the file — they are now
the floor and the ceiling.

Icon glyph sizes are deliberately excluded. A 7px status dot and a 38px menu
button are absolute by design; nothing about them should follow a viewport.

## Phone: the chart height

`ui/markets/ChartHeight.kt` holds the only height knob in dp:

```
chartHeightDp(screenWidthDp, screenHeightDp, paneCount): Int
  landscape = width > height
  share     = 0.62 landscape / 0.55 portrait
  ceiling   = 360 landscape / 520 portrait
  base      = (height * share) bounded to [240, ceiling]
  panes     = base + 110 when the layout shows more than two panes
  return      panes bounded to [240, 620]
```

It replaces `(if (landscape) 300.dp else 336.dp) + bonus`, which filled barely a
third of a large phone and crowded a small one. The rule is pure arithmetic, kept
out of the composable so `kotlinc` can run it — see `run-native-chart-sizing.sh`.

The chart card lives in a `LazyColumn`, so a taller chart scrolls instead of
compressing everything below it, and `SplitChartGrid` divides that height with
`weight(1f)` per row, so the panes stay proportional inside it.

The card itself is the screen on a phone: it runs edge to edge in both frames
(the Classic list pads only its heading row, the Bento markets route pads only
the tile and pills above the workspace), and a single Bento pane floors at
380dp so the plot never reads as a stamp inside its own card. Full screen gives
the plot the rest: the timeframe row stays compact in both orientations, its
close tile is 38dp, and the floating pencil/bell pair sits above the time axis
instead of over it.

## Web: the same rule in CSS

`assets/remote/styles/dossier.css`:

| box | was | now |
| --- | --- | --- |
| one chart | `height: 420px` | `clamp(240px, 52vh, 520px)` |
| narrow chart | `height: 320px` | `clamp(220px, 46vh, 320px)` |
| `split-h` rows | `repeat(2, 340px)` | `repeat(2, clamp(190px, 30vh, 340px))` |
| `grid` rows | `repeat(2, 300px)` | `repeat(2, clamp(170px, 26vh, 300px))` |
| `six` rows | `repeat(2, 280px)` | `repeat(2, clamp(150px, 24vh, 280px))` |
| `nine` rows | `repeat(3, 230px)` | `repeat(3, clamp(130px, 18vh, 230px))` |
| QR image | `176px × 176px` | `clamp(132px, 42vw, 176px)` + `aspect-ratio: 1` |
| page column | `max-width: 1400px`, left-aligned | same cap, `margin-inline: auto` |
| nav drawer | `width: 300px` | `clamp(240px, 22vw, 300px)` |
| AI skill rail | `width: 300px` | `clamp(220px, 24vw, 300px)` |

The split rows are the web twin of the phone's fixed chart height: the card was
as tall as it was drawn on the machine it was drawn on.

Two more shapes were breaking on a phone:

* six and nine panes laid out **three across**, which on a 390px phone leaves
  ~100px slivers; below 700px they fold to two columns with `grid-auto-rows` so
  the added rows still have a real height;
* `min-width: NNNpx` on toolbar controls, the layout menu and the object menu
  overflowed their own row. They are now `min(NNNpx, 100%)` — the same preference,
  bounded by the container. A `min-width` cannot overflow into anything, so
  `min-height` was left alone: the page scrolls.

`Chart` already re-measures through a `ResizeObserver`, so folding the columns
redraws at the new size instead of leaving a stale canvas.

## Television: the same layout, at a reading size

The rules above make the dashboard *fit* any window. They do not make it
*readable* from three metres: a 75-inch television reports a 1280–1920 px
viewport to its browser, so a 13–16 px label is a few millimetres tall on the
wall, and the chart is drawn at the device's own pixel ratio and upscaled.
The fix is not another breakpoint — it is the one knob the whole document
follows, `js/ui-scale.js`:

* a CSS `zoom` on `<html>` (`data-ui-scale="175"`, `--ui-zoom: 1.75`), chosen
  before the first paint by a classic script in `<head>`. `auto` (the default)
  scales only on a television user agent — 175 % on a ≥1600 px viewport, 150 %
  on a 720p one — and both Settings → Appearance pages offer the steps
  (100–250 %) by hand. The value lives in the browser (`yildirim.ui.scale`),
  because it describes the screen, not the phone;
* every `vh`/`vw`/`dvh` in `bento.css`, `bento-desktop.css`, `dossier.css` and
  `ai-console.css` is divided by the same factor — `calc(74vh / var(--ui-zoom, 1))`
  — so a `100dvh` sheet is still exactly one screen tall. `python3
  tools/zoom-aware-viewport-units.py --check` fails when a new raw viewport
  unit appears;
* `js/viewport.js` is the only place that reads geometry under zoom. A rect is
  layout px on Chromium before 128 and visual px after it; `layoutRect()` tells
  the two apart, `viewportWidth()` is the window in layout px, and
  `canvasPixelRatio()` multiplies the chart's backing store by the factor so
  lines stay crisp. Pointer handling, tooltips and the chart go through these;
* media queries are unaffected by zoom, so the phone layouts in the table
  above keep firing exactly as before.

The television browser is also older than the phone's (Chromium 92 on a
2021 set), which is a separate failure: `matchMedia(...).addEventListener`
throws there, and one throw at module top level leaves an empty root. Every
media-query listener goes through `onMediaChange()` in `viewport.js`
(`addListener` fallback), `Array.prototype.at` is not used, and each document
carries a static "starting" card that `js/boot-watchdog.js` turns into an
explanation with a way to the other style when the module graph does not come
up. `tools/tests/tv-screen-browser.cjs` proves all of it in a real Chromium.

## Guards

```
python3 tools/tests/check-responsive-sizing.py      # both surfaces, static
bash    tools/tests/run-native-chart-sizing.sh      # the dp maths, compiled
python3 tools/zoom-aware-viewport-units.py --check  # no raw vh/vw/dvh outside the zoom divisor
node    tools/tests/tv-screen-browser.cjs           # real Chromium: older engine, television scale, watchdog
```

`check-responsive-sizing.py` parses every declaration with its selector and
media context and fails when a structural box is one fixed number, when a grid
row track is pinned, when a `min-width` can exceed its container, when `.view`
is capped but not centred, when the 6/9-pane grids stop folding on a phone, or
when `MarketsScreen` carries its own constant again. It matches the *subject* of
a selector, so `.chart-card .button { height: 34px }` is not mistaken for a page
box.

Both were mutation-tested: restoring `height: 420px`, the fixed QR, the
left-aligned column, a pinned row track, an unbounded `min-width`, and the old
flat chart height in `MarketsScreen` each make a guard fail.

jsdom has no layout engine, so nothing here proves a pixel — it proves the
declarations say "follow the window" instead of "be exactly this". The visual
check is `PORT=8080 node tools/preview-dashboard.mjs`.
