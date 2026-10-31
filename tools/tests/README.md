# Remote dashboard regression smoke tests

Install the test-only DOM dependency (not shipped in the Android assets):

```sh
npm install --no-save --package-lock=false jsdom
node --experimental-default-type=module tools/tests/remote-dashboard.mjs
```

Covers successful journal loading (spinner removal), search/filter empty-state
cleanup, news failure handling with usable week navigation, chart instrument
search, chart canvas rendering/wheel handling, and the AI console layout mounts.
All API data in the test is fixture data, never production fallback data.
These are DOM smoke tests, not Android builds or pixel-level browser tests.
Regression coverage also includes the grouped Markets icon controls, styled
history-select wrapper, AI icon-button labels and persisted HH:mm message
timestamps (including midnight), numeric epoch strings and invalid input.

The AI console stylesheet is adapted from AkhalTeke7/Trading-Alert-System
(`Public/css/ai.css`, master), under its MIT license preserved in
`app/src/main/assets/remote/licenses/Trading-Alert-System.txt`. It retains the
existing phone-side AI runner, skills, provider vault and tool authorization;
it does not import the reference project's backend or external CDN dependencies.

Additional regression coverage: failed news requests stay visible when filters
change; Markdown tables, notes, code and unsafe input; selectable chart-history
sizes; normal chart panning does not create alerts, but an explicit alert-line
gesture emits a target price for human review before saving.

The PDF settings/console redesign tests also check that exactly one settings
section stays open, session/watchlist and remote access remain reachable,
suggested prompts populate (but do not submit) the composer, and consecutive
streaming chunks continue rendering safe Markdown.

Analyze regression coverage: all three tabs mount, Overview uses server stats,
Calendar marks/selects a real fixture day and opens its dossier, and pair filters
are forwarded to `/api/journal/stats`. The endpoint uses the native
`analyzeJournal` function for both platforms, including optional pair, outcome,
strategy and search filters; monthly display derives from its daily aggregates.

Run `python3 tools/tests/check-navy-theme.py` for the Navy theme's Android/CSS
palette parity, registration and key text-contrast checks. UI accent (turquoise)
is deliberately separate from loss/error (coral) and profit (mint).

Run `python3 tools/tests/check-themed-surfaces.py` for Night/Day/Dawn/Navy
surface-token parity and WCAG AA contrast checks for filled button text,
performance card text, profit/loss figures, alpha-composited secondary labels,
and danger buttons. Card and filled-control surfaces are independent of body
text (`bone`). Day now uses black fills/light text, Night white fills/dark
text, Dawn cream/forest and Navy turquoise/navy. Profit/loss colors on the
white Night cards have darker, contrast-safe counterparts.

Run `python3 tools/tests/check-brand-assets.py` with Pillow installed for the
supplied logo's byte-identical foreground, exact white-background compositing,
favicon sizes and adaptive launcher wiring. No AI-generated/retraced artwork is
used. Adaptive foreground uses a 12dp inset (previously 6dp), reducing the
artwork by 12.5%. Five density-specific launcher rasters are Lanczos-sampled
from the untouched 1024px original, rather than relying on runtime bitmap
downsampling; no additional source detail is invented. Android
small notification icons intentionally keep the existing monochrome vector;
the OS treats those as alpha masks, not full-colour brand images.

Run `python3 tools/tests/check-native-layout.py` for source-level guards on the
responsive calendar summary and edge-to-edge IME handling. This is not a Compose
layout test. On-device checks still required:
- On a narrow phone, Calendar summary has two columns/two rows and `+25.00`
  stays on one line. On wider content it uses four columns. Repeat with larger
  system font sizes and a large negative net value (single-line ellipsis rather
  than wrapping when a value cannot fit).
- Focus AI input with Persian/English keyboards, type multiline text and send;
  the composer should stay above the keyboard, with conversation space shrinking.
  Bottom navigation hides while the keyboard is present and returns on dismissal.
  Check keyboard opening/closing in portrait and landscape and with gesture/3-button
  navigation; hardware keyboards must leave bottom navigation visible.

Journal image/detail regression checks: list and dossier thumbnails open a large
viewer using the authenticated stored-image URL; its Actual size/Fit toggle
switches sizing without re-encoding the image. Nested Escape closes the image
viewer only, restores focus to the thumbnail, and leaves the dossier open. Image
load failures show an error, and dialog close buttons are direct header actions
rather than part of the title label. On a real desktop/mobile browser, still
check large-image sharpness, scrolling at actual size, fit sizing and the sticky
upper-right close button while scrolling a long dossier.

### Native-led Add/Edit trade contract

The reference is `JournalTradeForm` in Android `JournalScreen.kt`; the web form
must follow it, not expand the native form to match old web-only fields.

```sh
node --experimental-default-type=module tools/tests/journal-editor.mjs
python3 tools/tests/check-journal-form-parity.py
```

The DOM/payload suite covers Pair/Date, Long/Short and WIN/LOSS/BE choices,
WIN and first-strategy defaults, multi-select strategies with inline quick-add,
PnL (USD), Tags, Notes and three 1min/15min/1h chart slots with file/link/caption/
clear controls. Invalid dates, no strategies, pending file reads, and no notes
or chart prevent submission. New trade dates use local time and creation time
is the save time, like Android. Edits omit legacy-only entry/exit/timeframe/risk/
reasons/emotion/mistake fields so the existing partial-PUT contract preserves
them, and extra pre-existing image references are retained like the native form.

Each slot's uploaded data URL is decoded/stored by the existing phone repository
image writer (same as native picker); no base64 is persisted in the trade row.
The existing single `imageDataUrl` request shape remains compatible. Per-image
upload limit remains 4,000,000 base64 characters; oversized web files show an
error. No schema or new API endpoint was introduced.

These tests use fixtures and source guards, not a running phone API or Android
build. Before merging, save a web trade with three real images, open/edit it in
Android, then edit it in Android and reopen in web; compare date, outcome,
strategies, captions, slot positions and Notes. Verify old fields/extra images
survive editing, and check narrow-screen horizontal chart-card scrolling.

### Shared native/web economic calendar

```sh
node --experimental-default-type=module tools/tests/news-calendar.mjs
python3 tools/tests/check-news-sharing.py
```

Native and web now read/write the SAME existing `news_events_cache` preferences
and `v2_week_<Monday timestamp>` keys through `NewsEventCache`. Existing native
cached weeks remain readable. Native still refreshes as before; Remote Access
returns that saved week immediately instead of blocking on a second feed fetch.
Saved rows older than five minutes (or without a legacy timestamp) are explicitly
labeled as saved/stale. Refresh sends `refresh=1` to bypass the saved response;
a failed refresh returns same-week saved events with a warning, or a real 502
when no saved week exists. Custom country-set requests do not read/write the
canonical native cache. There is no new database or fabricated news data.

Both callers use `EventsApi.fetchCalendarWeek` for the -1/HTTP-rejection fallback
policy. The web's initial/Today requests let the PHONE choose its default week,
including next week on weekends. Country selection is a labeled dropdown;
filtering stays local and preserves error/stale notices.

DOM fixtures cover default-week selection, country filtering/selection persistence,
stale warnings, force-refresh requests and week-safe failure states. Python checks
are source guards only. On-device verification still required: load news in
Android, open web and compare the same week; disable upstream access and confirm
saved rows + warning survive Refresh; select another week with no saved rows and
confirm an honest error, then restore connectivity and Refresh for current data.
The sandbox cannot reach TradingView and has no Android SDK: upstream availability,
actual timeout recovery and SharedPreferences behavior have not been runtime tested.


### Journal chart zoom fidelity

Run `python3 tools/tests/check-journal-image-quality.py` for source-level guards.
The image writer now keeps a bounded high-detail decode (longest edge at most
4096px using power-of-two sampling) and stores PNG losslessly instead of resizing
to 1280px and applying JPEG quality 62. The full-screen viewer separately decodes
the detail bitmap in ARGB_8888 and bypasses the 1280px/RGB_565 preview memory cache.
Thumbnail lists still use the cheap preview path; large detail bitmaps are held
only by the visible lightbox, not retained in the thumbnail LRU. PNG/JPEG MIME
handling is preserved in authenticated image serving and self-contained backups.
No original is upscaled; files larger than the safety bound may still be sampled.
New images/backups can be substantially larger than before.

These guards are NOT Android decoder/rendering or memory tests. Validate on a
phone: upload a known 1920px/4K chart, zoom the lightbox and compare axis text to
the source; open thumbnails before zooming to ensure they do not downgrade the
viewer; repeatedly open/close large images and monitor memory on a low-RAM device.
Check both Android picker and web upload, PNG/legacy-JPEG web display, and backup
export/import. Existing low-resolution JPEG files cannot regain discarded detail;
re-attach the original source. Zoom beyond an image's real pixel resolution still
shows pixels, and the bounded decoder does not invent missing detail.

News presentation now follows native `NewsScreen` day dossiers rather than a
full-width table: numbered weekday cards, date heading/Today badge, importance
dot, device-local and UTC-4 times, Released state and Actual/Forecast/Previous
values. The API exposes the existing native weekday midnights and device timezone
so grouping/weekday labels do not depend on the laptop timezone. Current-week
cards omit past weekdays like Android; empty visible days remain explicit.
Importance and Country are matching 34px compact dropdowns; importance counts
respect country and visible weekdays. Saved data is a small neutral status strip,
not a red empty/error panel. Failed refresh with a usable saved response also
keeps this neutral strip; only an unavailable calendar without a saved response
uses the full error state. These changes do not remove stale-data disclosure.
The news DOM tests cover card grouping, empty weekdays, released/numeric values,
local/UTC-4 clocks and neutral status behavior. Actual desktop/mobile styling still
requires browser verification; DOM/source checks do not validate pixel fidelity.

### Trade result sharing — native and web

The user-supplied `trade_card_share.html` is the design reference, not a source
of demo trade values or its example artwork. Both platforms now use the same
bundled `remote/share-presets.json` (1440×960 landscape export, five named color palettes)
and three original AI-generated nature backgrounds: alpine lake, misty forest,
and warm coast. These JPG assets are bundled locally, need no external host,
and are not pictures copied from the reference HTML.

Native keeps its existing FileProvider/ACTION_SEND PNG flow. The card uses a
rounded card, real date/pair/direction/outcome, realized PnL, entry/exit/
strategy, journal note and entered display name. Name is required for export;
no result/PnL override or fabricated R-multiple is offered. Nature presets,
existing journal images, a custom photo and a color-only frame are available.
The existing native custom-photo picker/storage callback remains in use.

Web Journal cards and the trade dossier both expose Share. The live preview is
the export canvas; Save PNG works without Web Share, while Share PNG uses the
system share sheet only when file sharing is supported. Local HTTP/desktop
browsers fall back to a PNG download. A custom browser photo stays local and is
not uploaded to the trade API. External images can be blocked by CORS; failures
explain how to use a bundled/local image rather than exporting a broken card.

```sh
node --experimental-default-type=module tools/tests/share-card.mjs
python3 tools/tests/check-share-presets.py
```

Coverage: real-data canvas commands, no fabricated zero PnL, name gating,
theme/photo choices, color-only mode, PNG export/system-share fallback, shared
asset wiring and palette contrast. Canvas is mocked in DOM tests: these do NOT
verify actual PNG pixels, fonts, browser downloads or Android rendering. Device
checks still required: compare preview/export across native and web, switch all
palettes/backgrounds, enter long/Persian names and negative/missing PnL, test local
HTTP download and secure-browser file sharing, custom-photo/CORS failure cases,
and Android share target permissions. No Android build or real share intent has
been exercised in the sandbox.


#### Landscape structure with independent artwork and uploaded chart

The user's confirmed choice is character on the RIGHT, trading data on the LEFT.
The export is now 1440×960 while retaining the serif/mono typography and five
existing palettes. Background images cover the full card under a readability tint;
character art is independently selected, contained without cropping on the right.
A separate small chart inset at bottom-left uses the actual trade image (first
image by default), with No chart and per-image selection. Missing charts never
become a generated/nature picture or fabricated graph. Background, color palette,
character and chart selections do not overwrite one another or the saved trade.

The character catalog now consists exclusively of the ten user-supplied images
`image-26.png` through `image-35.png`, plus the earlier `image-25.png` artwork.
All eleven files are copied byte-for-byte: no cropping, matting, background
removal or watermark edits. The eight generated character PNGs have been removed
from both the catalog and APK assets. Nature backgrounds remain available as
before; this replacement affects the right-side artwork catalog only. Neither
OKX branding, QR code, leverage nor example return figures is used.
Palette, background and character catalogs live in the same manifest on both
platforms. PNG download/native share behavior is unchanged.

Optional real canvas raster tests (not Android or a browser engine):

```sh
npm install --no-save --package-lock=false @napi-rs/canvas
node --experimental-default-type=module tools/tests/share-card-raster.mjs
```

This renders/encodes all 55 palette/artwork combinations using bundled fonts
and a test-only chart, without writing output unless an explicit path is supplied.
DOM tests additionally verify the supplied-art option, independent small-chart
selector, real trade values and export fallback. Asset guards check the supplied
image hash and exact hashes of all eleven supplied images. Actual Android compilation,
share intents and browser screenshot parity still require on-device checks.


Replacement artwork regression: `tools/tests/share-artwork-hashes.json` records
the original bytes of all eleven requested images. The asset guard checks the
catalog, file set and SHA-256 for each image, ensuring no generated character
remains and no supplied background/signature is silently modified. The same
shared catalog feeds both Android and web without changing export logic.
