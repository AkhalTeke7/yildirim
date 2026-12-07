/**
 * Centre a horizontal note in a 3×3 frame attached to a sloped drawing line.
 * The horizontal side chooses a station along the segment; the vertical side
 * chooses the upper, on-line, or lower side of its local normal. Using the
 * segment's actual frame avoids mixing the x from one endpoint with the y from
 * the other (the phantom corner of a diagonal line's axis-aligned bounds).
 */
export function lineNoteCenter({
  x1, y1, x2, y2,
  horizontal = 'left', vertical = 'top',
  width = 0, height = 0, gap = 6,
} = {}) {
  const values = [x1, y1, x2, y2, width, height, gap];
  if (!values.every(Number.isFinite) || width < 0 || height < 0 || gap < 0) return null;

  // Give left/right a stable screen-space meaning even when the user drew the
  // segment in reverse. A vertical segment has no left endpoint, so use its top.
  const nearVertical = Math.abs(x2 - x1) <= 0.001;
  let ax = x1, ay = y1, bx = x2, by = y2;
  if (bx < ax || (nearVertical && by < ay)) {
    [ax, bx] = [bx, ax];
    [ay, by] = [by, ay];
  }

  const dx = bx - ax, dy = by - ay;
  const length = Math.hypot(dx, dy);
  if (!Number.isFinite(length) || length < 0.001) return null;
  const tx = dx / length, ty = dy / length;

  // Screen-up normal; for an exactly vertical segment use its left side as the
  // deterministic equivalent of "top".
  let nx = ty, ny = -tx;
  if (ny > 0 || (Math.abs(ny) <= 0.001 && nx > 0)) {
    nx = -nx;
    ny = -ny;
  }

  // Project the axis-aligned text block onto both local axes. The endpoint
  // insets and normal offset keep the whole label clear of the line where room
  // allows, without letting a long note jump to a different anchor.
  const halfAlong = (Math.abs(tx) * width + Math.abs(ty) * height) / 2;
  const halfNormal = (Math.abs(nx) * width + Math.abs(ny) * height) / 2;
  const inset = Math.min(length / 2, halfAlong + gap);
  const along = horizontal === 'right' ? length - inset
    : horizontal === 'center' ? length / 2 : inset;
  const side = vertical === 'bottom' ? -(halfNormal + gap)
    : vertical === 'middle' ? 0 : halfNormal + gap;

  const x = ax + tx * along + nx * side;
  const y = ay + ty * along + ny * side;
  return Number.isFinite(x) && Number.isFinite(y) ? { x, y } : null;
}
