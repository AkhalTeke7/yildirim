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
  let alertMode = false;
  let alertDrag = false;
  let draftPrice = null;
  let alerts = [];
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
    drag = { x: event.clientX, y: event.clientY, offset, priceShift };
    canvas.setPointerCapture(event.pointerId);
    canvas.style.cursor = 'grabbing';
  });
  canvas.addEventListener('pointermove', (event) => {
    if (alertDrag) {
      draftPrice = pointerPrice(event) ?? draftPrice;
      schedule();
      return;
    }
    if (!drag || !geometry) return;
    offset = Math.round(drag.offset + (event.clientX - drag.x) / geometry.barWidth);
    priceShift = drag.priceShift + (event.clientY - drag.y) / geometry.plot.height;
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
  canvas.addEventListener('wheel', (event) => {
    event.preventDefault();
    visibleCount = Math.round(visibleCount * (event.deltaY > 0 ? 1.15 : 0.85));
    clampViewport();
    schedule();
  }, { passive: false });
  canvas.addEventListener('dblclick', () => { offset = 0; visibleCount = 120; priceShift = 0; clampViewport(); schedule(); });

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
    low += span * priceShift;
    high += span * priceShift;

    const volumeTop = plot.bottom - plot.height * VOLUME_LANE;
    const barWidth = plot.width / candles.length;
    const bodyWidth = Math.max(1, Math.min(barWidth * 0.68, 14));

    const xAt = (index) => plot.left + barWidth * index + barWidth / 2;
    const yAt = (price) => plot.top + ((high - price) / (high - low)) * (volumeTop - plot.top);

    geometry = { plot, candles, low, high, xAt, yAt, barWidth, volumeTop, maxVolume };

    drawGrid(plot, low, high, yAt, width);
    drawVolume(candles, barWidth, bodyWidth, plot, volumeTop, maxVolume);
    drawCandles(candles, barWidth, bodyWidth, xAt, yAt);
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
        offset = 0; visibleCount = 120; priceShift = 0;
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
