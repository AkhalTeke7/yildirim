/**
 * The candle chart — a canvas component drawn with the phone's own chart rules.
 *
 * Layout constants mirror `OpenChartSkin` (top margin 0.06, volume lane 0.16,
 * bottom margin 0.04), colours come from `GET /api/markets/chart` (the active skin
 * plus the stored candle pair), and drawings are the same data-space anchors the
 * app stores, so a trend line drawn on the phone shows up here at the same bar.
 *
 * It is a component, not a view: the markets page owns one instance and feeds it
 * whatever the WebSocket pushes.
 */

const TOP_MARGIN = 0.06;
const VOLUME_LANE = 0.16;
const BOTTOM_MARGIN = 0.04;
const AXIS_WIDTH = 64;
const TIME_HEIGHT = 20;
// Empty bars kept to the right of the newest candle, like a terminal's right
// margin: the last price never sits against the axis.
const RIGHT_GAP_BARS = 8;

export function createChart(root, { onHover = null, onAlert = null } = {}) {
  const canvas = document.createElement('canvas');
  canvas.style.width = '100%';
  canvas.style.height = '100%';
  root.appendChild(canvas);
  const ctx = canvas.getContext('2d');

  let snapshot = { symbol: '', interval: '', candles: [], status: 'Idle' };
  let style = defaultStyle();
  let drawings = [];
  let cursor = null;
  let frame = 0;
  let geometry = null;
  let visibleCount = 120;
  let offset = 0;
  let drag = null;
  let priceShift = 0;
  // Vertical scale of the price axis, 1 = the visible range as it comes from the
  // candles. Only the wheel over the price axis touches it.
  let priceZoom = 1;
  let alertMode = false;
  let alertDrag = false;
  let draftPrice = null;
  let alerts = [];
  // Indicator output for this chart (order blocks, plots, levels), run on the
  // phone through POST /api/indicators/run.
  let insights = { boxes: [], hlines: [], lines: [], plots: [], labels: [] };
  function pointerPrice(event) {
    if (!geometry) return null;
    const box = canvas.getBoundingClientRect();
    const y = event.clientY - box.top;
    const x = event.clientX - box.left;
    const { plot, high, low, volumeTop } = geometry;
    if (x < plot.left || x > plot.right || y < plot.top || y > volumeTop) return null;
    return high - (y - plot.top) / (volumeTop - plot.top) * (high - low);
  }
  canvas.style.touchAction = 'none';
  canvas.style.cursor = 'grab';
  function clampViewport() {
    const count = snapshot.candles?.length || 0;
    visibleCount = Math.min(Math.max(10, visibleCount), Math.max(10, count));
    offset = Math.max(0, Math.min(offset, Math.max(0, count - visibleCount)));
  }
  canvas.addEventListener('pointerdown', (event) => {
    if (event.button !== 0 || !geometry) return;
    if (alertMode) {
      const price = pointerPrice(event);
      if (price == null) return;
      draftPrice = price;
      alertDrag = true;
      canvas.setPointerCapture(event.pointerId);
      schedule();
      return;
    }
    // Which axis the drag belongs to is decided where it starts, once: a pointer on
    // the price scale resizes vertically, anywhere else walks through time. Mixing
    // the two was what made the chart feel like it was scrolled by a wrong hand.
    const box = canvas.getBoundingClientRect();
    const onPriceAxis = event.clientX - box.left >= geometry.plot.right;
    drag = onPriceAxis
      ? { mode: 'price', y: event.clientY, zoom: priceZoom }
      : { mode: 'time', x: event.clientX, offset };
    canvas.setPointerCapture(event.pointerId);
    canvas.style.cursor = onPriceAxis ? 'ns-resize' : 'grabbing';
  });
  canvas.addEventListener('pointermove', (event) => {
    if (alertDrag) {
      draftPrice = pointerPrice(event) ?? draftPrice;
      schedule();
      return;
    }
    if (!geometry) return;
    if (!drag) {
      canvas.style.cursor = wheelRegion(event) === 'price' ? 'ns-resize' : 'grab';
      return;
    }
    if (drag.mode === 'price') {
      // Drag up to tighten the range, down to open it out; time is untouched.
      const factor = Math.exp((event.clientY - drag.y) / Math.max(80, geometry.plot.height));
      const next = Math.max(0.4, Math.min(6, drag.zoom / factor));
      if (next !== priceZoom) {
        applyPriceZoom(next, event.clientY);
        schedule();
      }
      return;
    }
    offset = Math.round(drag.offset + (event.clientX - drag.x) / geometry.barWidth);
    clampViewport();
    schedule();
  });
  const endDrag = () => { drag = null; canvas.style.cursor = 'grab'; };
  canvas.addEventListener('pointerup', () => {
    if (alertDrag) {
      alertDrag = false;
      if (draftPrice != null) onAlert?.(draftPrice);
    }
    endDrag();
  });
  canvas.addEventListener('pointercancel', () => { alertDrag = false; draftPrice = null; endDrag(); schedule(); });
  canvas.addEventListener('lostpointercapture', endDrag);
  /**
   * The wheel belongs to whatever the pointer is over:
   *
   *  - the price axis on the right scales the chart vertically (and nothing else),
   *  - the time axis along the bottom walks through time,
   *  - the plot itself zooms time, keeping the candle under the cursor in place.
   *
   * That split is the whole point: the price scale and the time scale are separate
   * axes, so one gesture must never quietly change the other.
   */
  function wheelRegion(event) {
    const box = canvas.getBoundingClientRect();
    const x = event.clientX - box.left;
    const y = event.clientY - box.top;
    if (!geometry) return 'plot';
    if (x >= geometry.plot.right) return 'price';
    if (y >= geometry.plot.bottom) return 'time';
    return 'plot';
  }

  canvas.addEventListener('wheel', (event) => {
    event.preventDefault();
    const dir = event.deltaY > 0 ? 1 : -1;
    const region = wheelRegion(event);
    if (region === 'price') {
      zoomPrice(event, dir);
    } else if (region === 'time') {
      offset += dir * Math.max(1, Math.round(visibleCount * 0.08));
      clampViewport();
    } else {
      zoomTime(event, dir);
    }
    schedule();
  }, { passive: false });

  /**
   * Vertical zoom, anchored on the price under the cursor: the candle at the pointer
   * stays at the pointer while the range around it grows or shrinks.
   */
  function zoomPrice(event, dir) {
    const next = Math.max(0.4, Math.min(6, priceZoom * (dir > 0 ? 0.88 : 1 / 0.88)));
    applyPriceZoom(next, event.clientY);
  }

  /** Scales the price range to `next`, keeping the price under `clientY` in place. */
  function applyPriceZoom(next, clientY) {
    if (!geometry || next === priceZoom) return;
    const { plot, high, low, volumeTop, baseCentre, baseSpan } = geometry;
    const box = canvas.getBoundingClientRect();
    const y = Math.max(plot.top, Math.min(volumeTop, clientY - box.top));
    const fraction = (y - plot.top) / Math.max(1, volumeTop - plot.top);
    const anchor = high - fraction * (high - low);
    const nextSpan = (high - low) * (priceZoom / next);
    const nextHigh = anchor + fraction * nextSpan;
    const nextCentre = nextHigh - nextSpan / 2;
    priceShift = (nextCentre - baseCentre) / Math.max(1e-9, baseSpan);
    priceZoom = next;
  }

  /** Horizontal zoom, anchored on the candle under the cursor. */
  function zoomTime(event, dir) {
    if (!geometry) return;
    const count = snapshot.candles?.length || 0;
    if (!count) return;
    const { plot, barWidth, startIndex } = geometry;
    const box = canvas.getBoundingClientRect();
    const x = Math.max(plot.left, Math.min(plot.right, event.clientX - box.left));
    const hovered = startIndex + Math.floor((x - plot.left) / Math.max(1e-9, barWidth));
    const fromRight = (count - offset) - hovered;
    const next = Math.round(visibleCount * (dir > 0 ? 1.15 : 0.85));
    const clamped = Math.max(10, Math.min(Math.max(10, count), next));
    if (clamped === visibleCount) return;
    const scaled = fromRight * (clamped / visibleCount);
    visibleCount = clamped;
    offset = Math.round(count - (hovered + scaled));
    clampViewport();
  }
  canvas.addEventListener('dblclick', () => {
    offset = 0; visibleCount = 120; priceShift = 0; priceZoom = 1;
    clampViewport();
    schedule();
  });

  const observer = new ResizeObserver(() => schedule());
  observer.observe(root);

  canvas.addEventListener('mousemove', (event) => {
    const box = canvas.getBoundingClientRect();
    cursor = { x: event.clientX - box.left, y: event.clientY - box.top };
    schedule();
  });
  canvas.addEventListener('mouseleave', () => {
    cursor = null;
    onHover?.(null);
    schedule();
  });

  function schedule() {
    if (frame) return;
    frame = window.requestAnimationFrame(() => {
      frame = 0;
      draw();
    });
  }

  function resize() {
    const ratio = window.devicePixelRatio || 1;
    const width = Math.max(1, root.clientWidth);
    const height = Math.max(1, root.clientHeight);
    if (canvas.width !== Math.round(width * ratio) || canvas.height !== Math.round(height * ratio)) {
      canvas.width = Math.round(width * ratio);
      canvas.height = Math.round(height * ratio);
    }
    ctx.setTransform(ratio, 0, 0, ratio, 0, 0);
    return { width, height };
  }

  function draw() {
    const { width, height } = resize();
    ctx.clearRect(0, 0, width, height);
    ctx.fillStyle = style.background;
    ctx.fillRect(0, 0, width, height);

    clampViewport();
    const allCandles = snapshot.candles || [];
    const end = allCandles.length - offset;
    const candles = allCandles.slice(Math.max(0, end - visibleCount), end);
    const plot = {
      left: 8,
      right: width - AXIS_WIDTH,
      top: height * TOP_MARGIN,
      bottom: height * (1 - BOTTOM_MARGIN) - TIME_HEIGHT,
    };
    plot.width = Math.max(10, plot.right - plot.left);
    plot.height = Math.max(10, plot.bottom - plot.top);

    if (!candles.length) {
      watermark(width, height, snapshot.status || 'No candles');
      geometry = null;
      return;
    }

    let low = Infinity;
    let high = -Infinity;
    let maxVolume = 0;
    candles.forEach((candle) => {
      low = Math.min(low, candle.l);
      high = Math.max(high, candle.h);
      maxVolume = Math.max(maxVolume, candle.v || 0);
    });
    if (!Number.isFinite(low) || !Number.isFinite(high)) {
      watermark(width, height, 'Waiting for candles');
      return;
    }
    const span = high - low || Math.max(high * 0.001, 0.0001);
    low -= span * 0.04;
    high += span * 0.04;
    // The range before pan and zoom: the wheel maths works in these units, so a
    // vertical zoom can be expressed as a shift of the same base range.
    const baseCentre = (low + high) / 2;
    const baseSpan = high - low;
    const shift = span * priceShift;
    low += shift;
    high += shift;
    if (priceZoom !== 1) {
      // Scale around the middle of the range, so zooming in tightens the candles
      // instead of sliding them off the plot.
      const centre = (low + high) / 2;
      const half = ((high - low) / 2) / priceZoom;
      low = centre - half;
      high = centre + half;
    }

    const volumeTop = plot.bottom - plot.height * VOLUME_LANE;
    const barWidth = plot.width / (candles.length + RIGHT_GAP_BARS);
    const bodyWidth = Math.max(1, Math.min(barWidth * 0.68, 14));

    const xAt = (index) => plot.left + barWidth * index + barWidth / 2;
    const yAt = (price) => plot.top + ((high - price) / (high - low)) * (volumeTop - plot.top);

    // `startIndex` is the global index of the first visible bar, so indicator
    // anchors in time land on the same candle while the chart pans.
    const startIndex = Math.max(0, end - candles.length);
    geometry = {
      plot, candles, low, high, xAt, yAt, barWidth, volumeTop, maxVolume,
      all: allCandles, startIndex, baseCentre, baseSpan,
    };

    drawGrid(plot, low, high, yAt, width);
    drawVolume(candles, barWidth, bodyWidth, plot, volumeTop, maxVolume);
    drawCandles(candles, barWidth, bodyWidth, xAt, yAt);
    drawInsights(plot, high, low, yAt, allCandles);
    drawDrawings(xAt, yAt, plot);
    ctx.save();
    ctx.font = '11px "JetBrains Mono", monospace';
    const levels = alerts.map((a) => ({ price: Number(a.targetPrice ?? a.target), label: 'Alert' }));
    if (draftPrice != null) levels.push({ price: draftPrice, label: 'New alert' });
    levels.forEach(({ price, label }) => {
      const y = yAt(price);
      if (!Number.isFinite(price) || y < plot.top || y > volumeTop) return;
      ctx.strokeStyle = style.accent;
      ctx.fillStyle = style.accent;
      ctx.setLineDash([6, 4]);
      ctx.beginPath(); ctx.moveTo(plot.left, y); ctx.lineTo(plot.right, y); ctx.stroke();
      ctx.fillText(`${label} · ${price.toFixed(axisPrecision(high - low))}`, plot.left + 8, y - 6);
    });
    ctx.restore();
    drawAxis(plot, low, high, yAt, width, height);
    drawTimeAxis(candles, xAt, plot, height, barWidth);
    drawLegend(width);
    drawCrosshair(width, height);
  }

  /**
   * Last bar index whose time is <= [time], so an indicator box anchored in
   * time stays on the same candle while the chart pans.
   */
  function barAtTime(all, time) {
    if (!all.length) return -1;
    let lo = 0;
    let hi = all.length - 1;
    if (time <= all[0].t) return 0;
    if (time >= all[hi].t) return hi;
    while (lo < hi) {
      const mid = (lo + hi + 1) >> 1;
      if (all[mid].t <= time) lo = mid; else hi = mid - 1;
    }
    return lo;
  }

  function drawInsights(plot, high, low, yAt, all) {
    const scale = plot.height / Math.max(1e-9, high - low);
    const xOfTime = (time, startIndex) => {
      const index = barAtTime(all, time);
      if (index < 0) return null;
      return plot.left + (index - startIndex + 0.5) * geometry.barWidth;
    };
    const startIndex = geometry.startIndex;
    const yOf = (price) => {
      if (!Number.isFinite(price)) return null;
      const y = yAt(price);
      return Math.max(plot.top - 4, Math.min(plot.bottom + 4, y));
    };
    ctx.save();
    ctx.beginPath();
    ctx.rect(plot.left, plot.top, plot.right - plot.left, plot.bottom - plot.top);
    ctx.clip();
    // zones → levels → series → labels, the same order the phone paints
    (insights.boxes || []).forEach((box) => {
      const x1 = xOfTime(box.leftTime, startIndex);
      if (x1 == null) return;
      const open = box.extendRight || box.rightTime >= Number.MAX_SAFE_INTEGER / 8;
      const x2 = open ? plot.right : xOfTime(box.rightTime, startIndex);
      if (x2 == null) return;
      const left = Math.min(x1, x2);
      const right = Math.max(x1, x2);
      if (right - left < 1) return;
      const top = yOf(Math.max(box.top, box.bottom));
      const bottom = yOf(Math.min(box.top, box.bottom));
      if (top == null || bottom == null) return;
      const fillAlpha = Number.isFinite(box.fillAlpha) ? box.fillAlpha : 0.18;
      if (fillAlpha > 0.01) {
        ctx.globalAlpha = Math.min(1, fillAlpha);
        ctx.fillStyle = box.fill || 'transparent';
        ctx.fillRect(left, top, right - left, Math.max(1, bottom - top));
        ctx.globalAlpha = 1;
      }
      const borderAlpha = Number.isFinite(box.borderAlpha) ? box.borderAlpha : 1;
      if (borderAlpha > 0.01 && box.border) {
        ctx.globalAlpha = Math.min(1, borderAlpha);
        ctx.strokeStyle = box.border;
        ctx.lineWidth = Math.max(1, Math.min(4, box.borderWidth || 1));
        ctx.setLineDash(box.dashed ? [5, 3] : []);
        ctx.strokeRect(left + 0.5, top + 0.5, Math.max(1, right - left - 1), Math.max(1, bottom - top - 1));
        ctx.setLineDash([]);
        ctx.globalAlpha = 1;
      }
    });
    (insights.hlines || []).forEach((line) => {
      const y = yOf(line.price);
      if (y == null) return;
      ctx.strokeStyle = line.color || style.grid;
      ctx.lineWidth = 1;
      ctx.setLineDash(line.dashed ? [5, 3] : []);
      ctx.beginPath();
      ctx.moveTo(plot.left, y);
      ctx.lineTo(plot.right, y);
      ctx.stroke();
      ctx.setLineDash([]);
    });
    (insights.lines || []).forEach((line) => {
      const x1 = xOfTime(line.startTime, startIndex);
      const y1 = yOf(line.startPrice);
      if (x1 == null || y1 == null) return;
      const open = line.endTime >= Number.MAX_SAFE_INTEGER / 8;
      const x2 = open ? plot.right : xOfTime(line.endTime, startIndex);
      const y2 = yOf(line.endPrice);
      if (x2 == null || y2 == null) return;
      ctx.strokeStyle = line.color || style.accent;
      ctx.lineWidth = Math.max(1, Math.min(4, line.width || 1));
      ctx.setLineDash(line.dashed ? [5, 3] : []);
      ctx.beginPath();
      ctx.moveTo(x1, y1);
      ctx.lineTo(x2, y2);
      ctx.stroke();
      ctx.setLineDash([]);
    });
    (insights.plots || []).forEach((plot_) => {
      const values = plot_.values || [];
      if (!values.length) return;
      ctx.strokeStyle = plot_.color || style.accent;
      ctx.lineWidth = Math.max(1, Math.min(4, plot_.width || 1));
      ctx.beginPath();
      let started = false;
      values.forEach((value, index) => {
        if (!Number.isFinite(value)) { started = false; return; }
        const x = plot.left + (index - startIndex + 0.5) * geometry.barWidth;
        const y = yOf(value);
        if (y == null || x < plot.left - 2 || x > plot.right + 2) { started = false; return; }
        if (!started) { ctx.moveTo(x, y); started = true; } else ctx.lineTo(x, y);
      });
      ctx.stroke();
    });
    (insights.labels || []).forEach((label) => {
      const x = xOfTime(label.time, startIndex);
      const y = yOf(label.price);
      if (x == null || y == null || !label.text) return;
      ctx.font = '10px "JetBrains Mono", monospace';
      const width = ctx.measureText(label.text).width + 8;
      const top = label.above === false ? y + 4 : y - 16;
      ctx.fillStyle = style.crosshairChip;
      ctx.fillRect(x - width / 2, top, width, 13);
      ctx.fillStyle = label.color || style.chipText;
      ctx.fillText(label.text, x - width / 2 + 4, top + 10);
    });
    ctx.restore();
  }

  function drawGrid(plot, low, high, yAt, width) {
    ctx.save();
    ctx.strokeStyle = style.grid;
    ctx.lineWidth = 1;
    const steps = 5;
    for (let index = 0; index <= steps; index += 1) {
      const price = low + ((high - low) * index) / steps;
      const y = Math.round(yAt(price)) + 0.5;
      ctx.beginPath();
      ctx.moveTo(plot.left, y);
      ctx.lineTo(width - AXIS_WIDTH, y);
      ctx.stroke();
    }
    ctx.restore();
  }

  function drawVolume(candles, barWidth, bodyWidth, plot, volumeTop, maxVolume) {
    if (!maxVolume) return;
    ctx.save();
    ctx.globalAlpha = 0.18; // OpenChartSkin.VOLUME_ALPHA
    candles.forEach((candle, index) => {
      const up = candle.c >= candle.o;
      ctx.fillStyle = up ? style.bull : style.bear;
      const height = ((candle.v || 0) / maxVolume) * (plot.bottom - volumeTop);
      const x = plot.left + barWidth * index + (barWidth - bodyWidth) / 2;
      ctx.fillRect(x, plot.bottom - height, bodyWidth, height);
    });
    ctx.restore();
  }

  function drawCandles(candles, barWidth, bodyWidth, xAt, yAt) {
    ctx.save();
    candles.forEach((candle, index) => {
      const up = candle.c >= candle.o;
      ctx.strokeStyle = up ? style.bull : style.bear;
      ctx.fillStyle = up ? style.bull : style.bear;
      const x = Math.round(xAt(index)) + 0.5;
      ctx.lineWidth = Math.max(1, bodyWidth > 4 ? 1.2 : 1);
      ctx.beginPath();
      ctx.moveTo(x, yAt(candle.h));
      ctx.lineTo(x, yAt(candle.l));
      ctx.stroke();
      const top = yAt(Math.max(candle.o, candle.c));
      const bottom = yAt(Math.min(candle.o, candle.c));
      const bodyHeight = Math.max(1, bottom - top);
      const left = x - bodyWidth / 2;
      if (up && bodyWidth > 3) {
        ctx.strokeRect(Math.round(left) + 0.5, Math.round(top) + 0.5, Math.round(bodyWidth), Math.round(bodyHeight));
      } else {
        ctx.fillRect(left, top, bodyWidth, bodyHeight);
      }
    });
    ctx.restore();
  }

  /** Data-space anchors -> pixels, with the same tool set the phone offers. */
  function drawDrawings(xAt, yAt, plot) {
    if (!drawings.length) return;
    const candles = snapshot.candles || [];
    const startIndex = Math.max(0, candles.length - offset - visibleCount);
    if (!candles.length) return;
    const timeAt = (index) => candles[index]?.t ?? 0;
    const indexOfTime = (time) => {
      let best = 0;
      let bestDistance = Infinity;
      candles.forEach((candle, index) => {
        const distance = Math.abs(candle.t - time);
        if (distance < bestDistance) {
          bestDistance = distance;
          best = index;
        }
      });
      return best - startIndex;
    };
    ctx.save();
    ctx.beginPath();
    ctx.rect(plot.left, plot.top, plot.width, plot.height);
    ctx.clip();
    ctx.lineWidth = 1.4;
    ctx.strokeStyle = style.accent;
    ctx.fillStyle = style.accent;
    drawings.forEach((drawing) => {
      const x1 = xAt(indexOfTime(drawing.t1));
      const y1 = yAt(drawing.p1);
      const x2 = xAt(indexOfTime(drawing.t2));
      const y2 = yAt(drawing.p2);
      ctx.globalAlpha = 0.9;
      ctx.beginPath();
      switch (drawing.tool) {
        case 'h':
          ctx.moveTo(plot.left, y1);
          ctx.lineTo(plot.right, y1);
          ctx.setLineDash([5, 4]);
          break;
        case 'v':
          ctx.moveTo(x1, plot.top);
          ctx.lineTo(x1, plot.bottom);
          ctx.setLineDash([5, 4]);
          break;
        case 'rect':
          ctx.setLineDash([]);
          ctx.globalAlpha = 0.16;
          ctx.fillRect(Math.min(x1, x2), Math.min(y1, y2), Math.abs(x2 - x1), Math.abs(y2 - y1));
          ctx.globalAlpha = 0.9;
          ctx.strokeRect(Math.min(x1, x2), Math.min(y1, y2), Math.abs(x2 - x1), Math.abs(y2 - y1));
          break;
        default:
          ctx.setLineDash([]);
          ctx.moveTo(x1, y1);
          ctx.lineTo(x2, y2);
      }
      ctx.stroke();
      ctx.setLineDash([]);
      void timeAt;
    });
    ctx.restore();
  }

  function drawAxis(plot, low, high, yAt, width, height) {
    ctx.save();
    ctx.fillStyle = style.axisText;
    ctx.font = '10px "JetBrains Mono", monospace';
    ctx.textAlign = 'left';
    ctx.textBaseline = 'middle';
    const steps = 5;
    const fixed = axisPrecision(high - low);
    for (let index = 0; index <= steps; index += 1) {
      const price = low + ((high - low) * index) / steps;
      ctx.fillText(price.toFixed(fixed), width - AXIS_WIDTH + 8, yAt(price));
    }
    // Last-price tag: the newest close sits in the axis, the way a terminal
    // marks the level still in play.
    const last = snapshot.candles?.[snapshot.candles.length - 1];
    const close = Number(last?.c);
    if (Number.isFinite(close) && close >= low && close <= high) {
      const y = yAt(close);
      const boxX = width - AXIS_WIDTH + 4;
      const boxW = AXIS_WIDTH - 10;
      const boxH = 18;
      ctx.fillStyle = style.crosshairChip;
      if (typeof ctx.roundRect === 'function') {
        ctx.beginPath();
        ctx.roundRect(boxX, y - boxH / 2, boxW, boxH, 4);
        ctx.fill();
      } else {
        ctx.fillRect(boxX, y - boxH / 2, boxW, boxH);
      }
      ctx.beginPath();
      ctx.arc(boxX, y, 2.5, 0, Math.PI * 2);
      ctx.fillStyle = style.chipText;
      ctx.fill();
      ctx.fillStyle = style.chipText;
      ctx.font = '10px "JetBrains Mono", monospace';
      ctx.fillText(close.toFixed(fixed), boxX + 8, y);
    }
    void plot;
    void height;
    ctx.restore();
  }

  function drawTimeAxis(candles, xAt, plot, height, barWidth) {
    ctx.save();
    ctx.fillStyle = style.axisText;
    ctx.font = '10px "JetBrains Mono", monospace';
    ctx.textAlign = 'center';
    ctx.textBaseline = 'top';
    const target = Math.max(2, Math.floor(plot.width / 110));
    const every = Math.max(1, Math.ceil(candles.length / target));
    for (let index = candles.length - 1; index >= 0; index -= every) {
      const candle = candles[index];
      const label = new Date(candle.t).toLocaleString('en-GB', {
        month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hour12: false,
      });
      ctx.fillText(label, xAt(index), height * (1 - BOTTOM_MARGIN) - TIME_HEIGHT + 6);
    }
    void barWidth;
    ctx.restore();
  }

  function drawLegend(width) {
    ctx.save();
    ctx.font = '11px "JetBrains Mono", monospace';
    ctx.textAlign = 'left';
    ctx.textBaseline = 'top';
    ctx.fillStyle = style.legendTitle;
    ctx.fillText(snapshot.symbol || '—', 14, 12);
    ctx.fillStyle = style.legendLabel;
    ctx.fillText(`${snapshot.interval || ''} · ${snapshot.candles?.length || 0} bars`, 14, 27);
    void width;
    ctx.restore();
  }

  function drawCrosshair(width, height) {
    if (!cursor || !geometry) return;
    const { plot, candles, low, high, barWidth, yAt } = geometry;
    if (cursor.x < plot.left || cursor.x > plot.right || cursor.y < plot.top || cursor.y > plot.bottom) {
      onHover?.(null);
      return;
    }
    const index = Math.max(0, Math.min(candles.length - 1, Math.floor((cursor.x - plot.left) / barWidth)));
    const candle = candles[index];
    const price = high - ((cursor.y - plot.top) / (geometry.volumeTop - plot.top)) * (high - low);
    ctx.save();
    ctx.strokeStyle = style.crosshair;
    ctx.lineWidth = 1;
    ctx.setLineDash([4, 4]);
    ctx.beginPath();
    ctx.moveTo(Math.round(plot.left + barWidth * index + barWidth / 2) + 0.5, plot.top);
    ctx.lineTo(Math.round(plot.left + barWidth * index + barWidth / 2) + 0.5, plot.bottom);
    ctx.moveTo(plot.left, Math.round(cursor.y) + 0.5);
    ctx.lineTo(plot.right, Math.round(cursor.y) + 0.5);
    ctx.stroke();
    ctx.setLineDash([]);

    const label = price.toFixed(axisPrecision(high - low));
    ctx.font = '10px "JetBrains Mono", monospace';
    const labelWidth = ctx.measureText(label).width + 12;
    ctx.fillStyle = style.crosshairChip;
    ctx.fillRect(width - AXIS_WIDTH + 4, cursor.y - 9, labelWidth, 18);
    ctx.fillStyle = style.chipText;
    ctx.textAlign = 'left';
    ctx.textBaseline = 'middle';
    ctx.fillText(label, width - AXIS_WIDTH + 10, cursor.y);
    ctx.restore();
    void yAt;
    onHover?.({ candle, price, index });
  }

  function watermark(width, height, text) {
    ctx.save();
    ctx.fillStyle = style.axisText;
    ctx.font = '11px "JetBrains Mono", monospace';
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillText(text, width / 2, height / 2);
    ctx.restore();
  }

  function axisPrecision(span) {
    if (span >= 1000) return 0;
    if (span >= 100) return 1;
    if (span >= 10) return 2;
    if (span >= 1) return 3;
    return 5;
  }

  schedule();

  return {
    update(next) {
      if (next && (next.symbol !== snapshot.symbol || next.interval !== snapshot.interval)) {
        offset = 0; visibleCount = 120; priceShift = 0; priceZoom = 1;
      }
      snapshot = next || snapshot;
      schedule();
    },
    setStyle(next) {
      style = { ...style, ...(next || {}) };
      schedule();
    },
    setAlertMode(enabled) {
      alertMode = enabled; alertDrag = false; draftPrice = null;
      canvas.style.cursor = enabled ? 'crosshair' : 'grab';
      schedule();
    },
    setAlerts(next) { alerts = Array.isArray(next) ? next : []; schedule(); },
    /** Boxes, levels, series and labels from the indicators attached to this chart. */
    setInsights(next) {
      insights = { boxes: [], hlines: [], lines: [], plots: [], labels: [], ...(next || {}) };
      schedule();
    },
    setDrawings(next) {
      drawings = Array.isArray(next) ? next : [];
      schedule();
    },
    redraw: schedule,
    destroy() {
      observer.disconnect();
      if (frame) window.cancelAnimationFrame(frame);
      canvas.remove();
    },
  };
}

function defaultStyle() {
  return {
    background: '#101010',
    grid: 'rgba(233, 228, 214, 0.08)',
    axisText: '#8b877b',
    crosshair: 'rgba(233, 228, 214, 0.4)',
    crosshairChip: '#2b2e31',
    chipText: '#f7f8f9',
    legendTitle: '#e9e4d6',
    legendLabel: '#8b877b',
    accent: '#3bc47a',
    bull: '#0ab312',
    bear: '#0f0f0f',
  };
}
