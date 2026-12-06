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

/**
 * Read a trade plan off whatever is actually on the chart.
 *
 * A position tool is the first and best source: it carries entry, target and
 * stop in one object. But a screenshot usually has the levels drawn as labeled
 * horizontal lines (`TP 4170`, `SL 4140`, `entry 4152`) or as a plain position
 * box whose stop was never dragged — and the send-to-journal sheet used to
 * file nothing at all in that case, leaving the entry with no TP/SL. This
 * reads a note or a shape label for a target/stop/entry keyword and pairs the
 * levels, so a chart full of labelled lines still files a complete trade.
 *
 * @returns {null | {direction: string, entry: number|null, target: number|null,
 *                   stop: number|null, riskReward: number|null, source: string}}
 */
export function detectTradePlan(drawings) {
  const list = Array.isArray(drawings) ? drawings.filter(Boolean) : [];
  const position = list.find((drawing) => isPosition(drawing.tool));
  if (position) {
    const stop = Number.isFinite(position.stopPrice) ? position.stopPrice : null;
    const reward = Math.abs(position.p2 - position.p1);
    const risk = stop == null ? null : Math.abs(position.p1 - stop);
    return {
      direction: position.tool === 'short' ? 'Short' : 'Long',
      entry: position.p1,
      target: position.p2,
      stop,
      riskReward: risk && risk > 0 && reward ? reward / risk : null,
      source: 'position',
    };
  }
  // Labelled horizontal levels: `h` lines (and any drawing whose note names a
  // level). Keys are matched on whole words so "support" is not read as `sp`.
  // English and Persian. The phone's parser matches this list exactly, because a
  // plan read here must be the plan the phone files; `\b` cannot be used for the
  // Persian words (they are not \w), so each language gets its own alternative.
  const TARGET = /\b(?:tp|t\/p|target|take[\s-]?profit|reward|exit|profit)(?![a-z])|(?:سود|حد\s*سود|تارگت|هدف)/i;
  const STOP = /\b(sl|s\/l|stop|stop[\s-]?loss|risk|invalidation)\b|(?:ضرر|حد\s*ضرر|استاپ|استاپ\s*لاس)/i;
  const ENTRY = /\b(?<!re-)(entry|enter|open|fill|buy|sell)\b|(?:ورود|انتری)/i;
  const labelled = [];
  list.forEach((drawing) => {
    const text = String(drawing.note || drawing.label || drawing.text || '').trim();
    const level = Number.isFinite(drawing.p1) ? drawing.p1 : null;
    if (level == null) return;
    if (TARGET.test(text)) labelled.push({ kind: 'target', price: level, text });
    else if (STOP.test(text)) labelled.push({ kind: 'stop', price: level, text });
    else if (ENTRY.test(text)) labelled.push({ kind: 'entry', price: level, text });
  });
  const target = labelled.find((entry) => entry.kind === 'target')?.price ?? null;
  const stop = labelled.find((entry) => entry.kind === 'stop')?.price ?? null;
  const entry = labelled.find((entry) => entry.kind === 'entry')?.price ?? null;
  if (target == null && stop == null) return null;
  // Direction: a target above the entry is long, below is short. Without an
  // entry the stop is the reference — the target belongs on the reward side of
  // the risk, so above the stop is long and below it is short.
  //
  // This used to pick the *lower* of target and stop, which is the stop whenever
  // the target is above it, so every level-only plan came out long — including a
  // short, where the stop is drawn on top. The phone's parser had the same bug.
  const reference = entry ?? stop ?? target;
  const direction = target != null && reference != null
    ? (target >= reference ? 'Long' : 'Short')
    : 'Long';
  const reward = entry != null && target != null ? Math.abs(target - entry) : null;
  const risk = entry != null && stop != null ? Math.abs(entry - stop) : null;
  return {
    direction,
    entry,
    target,
    stop,
    riskReward: risk && risk > 0 && reward ? reward / risk : null,
    source: 'levels',
  };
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
    if (/^position-(target|stop)-(start|end)$/.test(part)) {
      const [, level, edge] = part.split('-');
      return editDrawing(editDrawing(d, `position-${level}`, start, point), `position-${edge}`, start, point);
    }
    if (part === 'position-entry') d.p1 = point.p; else if (part === 'position-target') d.p2 = d.p1 + direction * Math.max(epsilon, direction * (point.p - d.p1));
    else if (part === 'position-stop') d.stopPrice = d.p1 - direction * Math.max(epsilon, -direction * (point.p - d.p1));
    else if (part === 'position-start') d.t1 = point.t;
    else if (part === 'position-end') d.t2 = point.t;
  } else if (part === 'h') d.p1 = d.p2 = point.p;
  else if (part === 'v') d.t1 = d.t2 = point.t;
  else if (part === 'edge-left') { if (d.t1 <= d.t2) d.t1 = point.t; else d.t2 = point.t; }
  else if (part === 'edge-right') { if (d.t1 <= d.t2) d.t2 = point.t; else d.t1 = point.t; }
  else if (part === 'edge-top') { if (d.p1 >= d.p2) d.p1 = point.p; else d.p2 = point.p; }
  else if (part === 'edge-bottom') { if (d.p1 >= d.p2) d.p2 = point.p; else d.p1 = point.p; }
  // A corner drags *both* axes at once, which is the whole point of it: the
  // single-edge parts above only ever moved one. Each corner is the edge pair it
  // sits on, so it reuses those two rules rather than duplicating the
  // orientation logic (which anchor is stored first differs per drawing).
  else if (part === 'rect-top-left' || part === 'rect-top-right' || part === 'rect-bottom-left' || part === 'rect-bottom-right') {
    const horizontal = part === 'rect-top-left' || part === 'rect-bottom-left' ? 'edge-left' : 'edge-right';
    const vertical = part === 'rect-top-left' || part === 'rect-top-right' ? 'edge-top' : 'edge-bottom';
    return editDrawing(editDrawing(d, horizontal, start, point), vertical, start, point);
  }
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
    if (d.points.length) { d.t1 = d.points[0].t; d.p1 = d.points[0].p; d.t2 = d.points[d.points.length - 1].t; d.p2 = d.points[d.points.length - 1].p; }
  } else {
    if (part === 'a' || part === 'ab') d.t1 = point.t;
    if (part === 'b' || part === 'ba') d.t2 = point.t;
    if (part === 'a' || part === 'ba') d.p1 = point.p;
    if (part === 'b' || part === 'ab') d.p2 = point.p;
  }
  return d;
}
