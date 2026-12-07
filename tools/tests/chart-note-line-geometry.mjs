import assert from 'node:assert/strict';
import { lineNoteCenter } from '../../app/src/main/assets/remote/js/drawing/note-layout.js';

// The screenshot's rising line used to combine the left endpoint's x with the
// other endpoint's top y, putting a top-left note in empty space above-left.
const screenshotLine = { x1: 89, y1: 231, x2: 344, y2: 68 };
const note = lineNoteCenter({ ...screenshotLine, horizontal: 'left', vertical: 'top', width: 20, height: 13, gap: 6 });
assert(note, 'the sloped segment gets a finite note anchor');
assert(note.x > 75 && note.x < 115 && note.y > 185 && note.y < 225,
  `top-left should stay beside the real lower-left endpoint, got ${JSON.stringify(note)}`);
assert(Math.hypot(note.x - 89, note.y - 68) > 100,
  'it must not use the phantom bounding-box corner');
assert.deepEqual(
  lineNoteCenter({ x1: screenshotLine.x2, y1: screenshotLine.y2, x2: screenshotLine.x1, y2: screenshotLine.y1,
    horizontal: 'left', vertical: 'top', width: 20, height: 13, gap: 6 }),
  note,
  'reversing the drawing gesture does not swap left/right placement',
);

// Exercise a full turn, including almost-vertical and exactly vertical segments.
for (const angle of [0, 15, 45, 89.999, 90, 120, 179, 210, 270, 315]) {
  const radians = angle * Math.PI / 180;
  const a = { x: 300, y: 200 };
  const b = { x: a.x + 100 * Math.cos(radians), y: a.y + 100 * Math.sin(radians) };
  const shared = { x1: a.x, y1: a.y, x2: b.x, y2: b.y, width: 46, height: 30, gap: 6 };
  for (const horizontal of ['left', 'center', 'right']) {
    for (const vertical of ['top', 'middle', 'bottom']) {
      const point = lineNoteCenter({ ...shared, horizontal, vertical });
      assert(point && Number.isFinite(point.x) && Number.isFinite(point.y),
        `finite ${vertical}-${horizontal} point at ${angle}°`);
    }
  }
  const center = lineNoteCenter({ ...shared, horizontal: 'center', vertical: 'middle' });
  assert(Math.abs(center.x - (a.x + b.x) / 2) < 1e-8 && Math.abs(center.y - (a.y + b.y) / 2) < 1e-8,
    `middle-center stays on the segment midpoint at ${angle}°`);
  const top = lineNoteCenter({ ...shared, horizontal: 'center', vertical: 'top' });
  const bottom = lineNoteCenter({ ...shared, horizontal: 'center', vertical: 'bottom' });
  const delta = { x: bottom.x - top.x, y: bottom.y - top.y };
  const line = { x: b.x - a.x, y: b.y - a.y };
  assert(Math.abs(delta.x * line.x + delta.y * line.y) < 1e-7,
    `top/bottom offsets stay perpendicular at ${angle}°`);
  assert(Math.hypot(delta.x, delta.y) > 0, `top and bottom differ at ${angle}°`);
}
assert.equal(lineNoteCenter({ x1: 3, y1: 4, x2: 3, y2: 4, width: 12, height: 12 }), null,
  'a degenerate line has no direction-dependent note frame');

console.log('OK — angled drawing notes stay on their segment frame at every tested degree');
