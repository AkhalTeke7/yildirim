/** Flat drawing groups. Selection always expands to whole existing groups. */
export function unitIds(drawings, id) {
  const drawing = drawings.find(d => d.id === id);
  if (!drawing) return [];
  return drawing.groupId ? drawings.filter(d => d.groupId === drawing.groupId).map(d => d.id) : [id];
}
export function expandSelection(drawings, ids) {
  return new Set([...ids].flatMap(id => unitIds(drawings, id)));
}
export function toggleUnit(drawings, selection, id) {
  const unit = unitIds(drawings, id), result = new Set(selection);
  if (!unit.length) return result;
  const remove = unit.every(item => result.has(item));
  for (const item of unit) remove ? result.delete(item) : result.add(item);
  return result;
}
export function groupSelection(drawings, ids, groupId) {
  const chosen = expandSelection(drawings, ids);
  if (chosen.size < 2 || !groupId) return drawings;
  return drawings.map(d => chosen.has(d.id) ? { ...d, groupId } : d);
}
export function ungroupSelection(drawings, ids) {
  const chosen = expandSelection(drawings, ids);
  if (![...chosen].some(id => drawings.find(d => d.id === id)?.groupId)) return drawings;
  return drawings.map(d => chosen.has(d.id) && d.groupId ? { ...d, groupId: '' } : d);
}

/** Finite data-space bounds; horizontal and vertical lines use their saved anchor. */
export function drawingBounds(drawings) {
  const points = drawings.flatMap(d => [{ t: d.t1, p: d.p1 }, { t: d.t2, p: d.p2 }, ...(Number.isFinite(d.stopPrice) ? [{ t: d.t1, p: d.stopPrice }] : []), ...(d.points || [])]);
  if (!points.length || points.some(p => !Number.isFinite(p.t) || !Number.isFinite(p.p))) return null;
  return points.reduce((b, p) => ({ minT: Math.min(b.minT, p.t), maxT: Math.max(b.maxT, p.t),
    minP: Math.min(b.minP, p.p), maxP: Math.max(b.maxP, p.p) }),
  { minT: Infinity, maxT: -Infinity, minP: Infinity, maxP: -Infinity });
}

/** Resize around the opposite edge/corner. Crossing is clamped to avoid inversion. */
export function resizeGroup(drawings, bounds, part, point) {
  if (!bounds || drawings.some(d => d.locked) || !Number.isFinite(point?.t) || !Number.isFinite(point?.p)) return drawings;
  const tSpan = bounds.maxT - bounds.minT, pSpan = bounds.maxP - bounds.minP;
  const left = part.includes('left'), right = part.includes('right');
  const top = part.includes('top'), bottom = part.includes('bottom');
  const scale = (value, anchor, original) => Math.min(100, Math.max(0.01, (value - anchor) / (original - anchor)));
  let sx = 1, sy = 1, anchorT = bounds.minT, anchorP = bounds.minP;
  if (tSpan > 0 && (left || right)) {
    anchorT = left ? bounds.maxT : bounds.minT;
    sx = scale(point.t, anchorT, left ? bounds.minT : bounds.maxT);
    // Do not create invalid/pre-epoch timestamps when expanding towards the left.
    if (left) sx = Math.min(sx, Math.max(0.01, (anchorT - 1) / tSpan));
  }
  if (pSpan > 1e-12 && (top || bottom)) {
    anchorP = top ? bounds.minP : bounds.maxP;
    sy = scale(point.p, anchorP, top ? bounds.maxP : bounds.minP);
  }
  const time = t => sx === 1 ? t : Math.max(1, Math.round(anchorT + (t - anchorT) * sx));
  const price = p => sy === 1 ? p : anchorP + (p - anchorP) * sy;
  return drawings.map(d => ({ ...d, t1: time(d.t1), t2: time(d.t2), p1: price(d.p1), p2: price(d.p2),
    ...(Number.isFinite(d.stopPrice) ? { stopPrice: price(d.stopPrice) } : {}),
    ...(d.points ? { points: d.points.map(p => ({ ...p, t: time(p.t), p: price(p.p) })) } : {}) }));
}

/** Clone each group to a fresh group, leaving independent drawings independent. */
export function duplicateDrawings(drawings, makeId) {
  const groups = new Map();
  return drawings.map(d => {
    if (d.groupId && !groups.has(d.groupId)) groups.set(d.groupId, makeId());
    return { ...d, id: makeId(), locked: false, groupId: d.groupId ? groups.get(d.groupId) : '',
      ...(d.points ? { points: d.points.map(p => ({ ...p })) } : {}) };
  });
}
