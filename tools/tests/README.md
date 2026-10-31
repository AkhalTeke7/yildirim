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
