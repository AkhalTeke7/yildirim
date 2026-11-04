/** Position tools keep entry, target and stop on the proper sides. */
export const isPosition = tool => tool === 'long' || tool === 'short';
export function positionLevels(tool, entry, pointerPrice, defaultDistance) {
  const direction = tool === 'long' ? 1 : -1;
  const epsilon = Math.max(Math.abs(entry) * 1e-9, 1e-9);
  const distance = Math.max(Math.abs(pointerPrice - entry) || defaultDistance, epsilon);
  return { p2: entry + direction * distance, stopPrice: entry - direction * distance };
}
export function positionRatio(d) {
  const risk = Math.abs(d.p1 - d.stopPrice);
  return Number.isFinite(risk) && risk > 0 ? Math.abs(d.p2 - d.p1) / risk : null;
}

/** Data-space edits shared by chart interaction and tests; the source is never mutated. */
export function editDrawing(original, part, start, point) {
  const d = { ...original };
  if (part === 'move') {
    const dt = point.t - start.t, dp = point.p - start.p;
    if (d.tool !== 'h') { d.t1 += dt; d.t2 += dt; }
    if (d.tool !== 'v') { d.p1 += dp; d.p2 += dp; }
    if (Number.isFinite(d.stopPrice)) d.stopPrice += dp;
    if (d.points) d.points = d.points.map(pt => ({ ...pt, t: pt.t + dt, p: pt.p + dp }));
  } else if (isPosition(d.tool) && part.startsWith('position-')) {
    const direction = d.tool === 'long' ? 1 : -1;
    const epsilon = Math.max(Math.abs(d.p1) * 1e-9, 1e-9);
    if (part === 'position-entry') {
      const dp = point.p - d.p1; d.p1 = point.p; d.p2 += dp; d.stopPrice += dp;
    } else if (part === 'position-target') d.p2 = d.p1 + direction * Math.max(epsilon, direction * (point.p - d.p1));
    else if (part === 'position-stop') d.stopPrice = d.p1 - direction * Math.max(epsilon, -direction * (point.p - d.p1));
    else if (part === 'position-start') d.t1 = point.t;
    else if (part === 'position-end') d.t2 = point.t;
  } else if (part === 'h') d.p1 = d.p2 = point.p;
  else if (part === 'v') d.t1 = d.t2 = point.t;
  else if (part === 'edge-left') { if (d.t1 <= d.t2) d.t1 = point.t; else d.t2 = point.t; }
  else if (part === 'edge-right') { if (d.t1 <= d.t2) d.t2 = point.t; else d.t1 = point.t; }
  else if (part === 'edge-top') { if (d.p1 >= d.p2) d.p1 = point.p; else d.p2 = point.p; }
  else if (part === 'edge-bottom') { if (d.p1 >= d.p2) d.p2 = point.p; else d.p1 = point.p; }
    else if (part === 'position-text') {
      d.textAnchorT = point.t; d.textAnchorP = point.p;
    } else if (part === 'channel-up' || part === 'channel-down') {
      const centerP = (d.p1 + d.p2) / 2;
      d.channelWidth = Math.max(0.1, Math.abs(point.p - centerP));
    } else if (part.startsWith('brush-')) {
    const pts = d.points || [];
    const minT = Math.min(...pts.map(pt => pt.t)), maxT = Math.max(...pts.map(pt => pt.t));
    const minP = Math.min(...pts.map(pt => pt.p)), maxP = Math.max(...pts.map(pt => pt.p));
    const nw = part === 'brush-nw';
    const fixedT = nw ? maxT : minT, movingT = nw ? minT : maxT;
    const fixedP = nw ? minP : maxP, movingP = nw ? maxP : minP;
    d.points = pts.map(pt => ({ ...pt,
      t: fixedT + (pt.t - fixedT) * (movingT === fixedT ? 1 : (point.t - fixedT) / (movingT - fixedT)),
      p: fixedP + (pt.p - fixedP) * (movingP === fixedP ? 1 : (point.p - fixedP) / (movingP - fixedP)),
    }));
    if (d.points.length) { d.t1 = d.points[0].t; d.p1 = d.points[0].p; d.t2 = d.points.at(-1).t; d.p2 = d.points.at(-1).p; }
  } else {
    if (part === 'a' || part === 'ab') d.t1 = point.t;
    if (part === 'b' || part === 'ba') d.t2 = point.t;
    if (part === 'a' || part === 'ba') d.p1 = point.p;
    if (part === 'b' || part === 'ab') d.p2 = point.p;
  }
  return d;
}
