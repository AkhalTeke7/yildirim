/** Data and interactive cumulative realised P&L for the Bento analysis hero. */
import { el, svgEl } from './kit.js';
import { realisedPnl, tradeOutcome, formatRealisedPnl } from '../journal-values.js';

const dateFor = trade => {
  if (trade.journalDate) return String(trade.journalDate).slice(0, 10);
  const d = new Date(Number(trade.createdAt));
  return Number.isFinite(d.getTime()) && trade.createdAt ? `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}` : '';
};
const timeFor = trade => Number(trade.createdAt) || 0;
const byId = (a, b) => String(a.id ?? '').localeCompare(String(b.id ?? ''), undefined, { numeric: true });
const pct = value => `${value >= 0 ? '+' : '−'}${Math.abs(value).toFixed(2)}%`;

export function equityModel(selected, allTrades = selected) {
  const sorted = [...selected].sort((a,b) => dateFor(a).localeCompare(dateFor(b)) || timeFor(a)-timeFor(b) || byId(a,b));
  const newest = [...allTrades].sort((a,b) => dateFor(b).localeCompare(dateFor(a)) || timeFor(b)-timeFor(a) || byId(b,a));
  const ranks = new Map(newest.map((trade, i) => [String(trade.id), i + 1]));
  let total = 0, won = 0, lost = 0, wins = 0, losses = 0;
  const days = new Map();
  const points = sorted.map(trade => {
    const outcome = tradeOutcome(trade), value = realisedPnl(trade);
    if (outcome === 'WIN') wins++; else if (outcome === 'LOSS') losses++;
    if (value != null) { total += value; if (value > 0) won += value; else lost += value; }
    const point = { trade, date: dateFor(trade), value, outcome, cumulative: total, rank: ranks.get(String(trade.id)) };
    if (!days.has(point.date)) days.set(point.date, []);
    days.get(point.date).push(point);
    return point;
  });
  const winRate = wins + losses ? Math.round(wins * 100 / (wins + losses)) : null;
  return { points, days, total, won, lost, wins, losses, noResult: sorted.length - wins - losses, winRate };
}

function ticksFor(values) {
  let low = 0, high = 0;
  for (const value of values) { low = Math.min(low, value); high = Math.max(high, value); }
  const extent = high - low;
  const raw = extent > 0 ? extent / 3 : 1;
  const power = 10 ** Math.floor(Math.log10(raw));
  const unit = raw / power;
  const step = (unit <= 1 ? 1 : unit <= 2 ? 2 : unit <= 5 ? 5 : 10) * power;
  let min = Math.floor(low / step) * step, max = Math.ceil(high / step) * step;
  if (min === max) { min -= step; max += step; }
  const ticks = [];
  for (let i = 0; i <= Math.round((max-min)/step); i++) ticks.push(Number((min+i*step).toPrecision(10)));
  return { min, max, ticks };
}

export function createEquityChart(model, onOpen) {
  const { points, days } = model;
  const plot = el('div', { class: 'b-equity__plot' });
  const chart = svgEl('svg', { class: 'b-equity__svg', role: 'group', 'aria-label': 'Cumulative realised P and L by trade' });
  const tip = el('div', { class: 'b-equity__tooltip', 'aria-hidden': 'true' });
  tip.inert = true;
  tip.addEventListener('wheel', event => {
    event.stopPropagation();
    if (!event.target.closest('.b-equity__trade-list')) event.preventDefault();
  }, { passive: false });

  plot.append(chart, tip);
  const axis = el('div', { class: 'b-equity__dates', 'aria-hidden': 'true' });
  const root = el('div', { class: 'b-equity' }, plot, axis);
  let active = -1, coords = [], markers = [], guide = null, observer = null, disposed = false, hideTimer = null;
  const grouped = date => days.get(date) || [];
  const activate = (index) => {
    if (index < 0 || index >= points.length) return;
    clearTimeout(hideTimer);
    if (active === index && tip.classList.contains('is-visible')) return;
    active = index;
    markers.forEach((m, i) => {
      m.classList.toggle('is-active', i === index);
      const mark = m.lastElementChild, pos = coords[i], selected = i === index;
      if (mark.tagName.toLowerCase() === 'circle') mark.setAttribute('r', selected ? '8' : '5');
      else { const size = selected ? 12 : 8; mark.setAttribute('x', pos.x-size/2); mark.setAttribute('y', pos.y-size/2); mark.setAttribute('width', size); mark.setAttribute('height', size); }
    });
    const { x, y } = coords[index];
    guide?.setAttribute('x1', x); guide?.setAttribute('x2', x); guide?.removeAttribute('visibility');
    const item = points[index], daily = grouped(item.date), last = daily[daily.length - 1];
    const dailyTotal = daily.reduce((sum, p) => sum + (p.value ?? 0), 0);
    tip.replaceChildren(
      el('div', { class: 'b-equity__tooltip-head' }, el('span', { text: item.date || 'Date unavailable' }), el('span', { text: `${daily.length} ${daily.length === 1 ? 'trade' : 'trades'}` })),
      el('div', { class: 'b-equity__trade-list', tabindex: '0', role: 'region', 'aria-label': 'Trades for this day' }, ...daily.map(p => el('button', { type: 'button', class: `b-equity__trade${p === item ? ' is-active' : ''}`, onClick: () => onOpen(p.trade, p.rank) },
        el('span', { class: `b-equity__result is-${p.outcome.toLowerCase()}`, text: p.outcome === 'WIN' || p.outcome === 'LOSS' ? p.outcome : '—' }),
        el('span', { class: 'b-equity__trade-info' }, el('strong', { text: p.trade.pair || '—' }), el('small', { text: `#${p.rank ?? '—'} · ${String(p.trade.direction || '—').toUpperCase()}` })),
        el('strong', { text: p.value === null ? '—' : formatRealisedPnl(p.trade) })))),
      el('div', { class: 'b-equity__tooltip-foot' }, el('span', { text: `DAY ${pct(dailyTotal)}` }), el('span', { text: `TOTAL ${pct(last.cumulative)}` })));
    tip.inert = false;
    tip.setAttribute('aria-hidden', 'false');
    tip.classList.add('is-visible');
    // Place horizontally if possible, otherwise above/below the point with a
    // scrollable constrained panel; it never covers the selected marker.
    const width = plot.clientWidth || 600, height = plot.clientHeight || 270;
    const tipWidth = Math.min(270, Math.max(0, width - 8));
    const gap = 14;
    tip.style.width = `${tipWidth}px`;
    const tradeList = tip.querySelector('.b-equity__trade-list');
    if (daily.length > 5) {
      const rows = [...tradeList.children];
      const firstFiveHeight = rows.slice(0, 5).reduce((sum, row) =>
        sum + row.getBoundingClientRect().height + (parseFloat(getComputedStyle(row).marginTop) || 0), 0);
      tradeList.style.maxHeight = `${firstFiveHeight || 280}px`;
    }
    // Contain wheel scrolling even at the list's first/last row. Never scroll
    // the underlying journal when a trader tries to scroll this panel.
    tradeList.addEventListener('wheel', event => {
      event.stopPropagation();
      if ((event.deltaY < 0 && tradeList.scrollTop <= 0) ||
          (event.deltaY > 0 && tradeList.scrollTop + tradeList.clientHeight >= tradeList.scrollHeight) || event.deltaX) {
        event.preventDefault();
      }
    }, { passive: false });

    const right = width - x - gap, left = x - gap;
    if (right >= tipWidth || left >= tipWidth) {
      tip.style.left = `${right >= tipWidth ? x + gap : x - gap - tipWidth}px`;
      tip.style.maxHeight = `${Math.max(0, height - 8)}px`;
      const h = Math.min(tip.scrollHeight || 200, height - 8);
      tip.style.top = `${Math.max(4, Math.min(height - h - 4, y - h / 2))}px`;
    } else {
      const below = height - y - gap, above = y - gap;
      const useBelow = below >= above;
      const available = Math.max(0, (useBelow ? below : above) - 4);
      tip.style.maxHeight = `${available}px`;
      const h = Math.min(tip.scrollHeight || 200, available);
      tip.style.left = `${Math.max(4, Math.min(width - tipWidth - 4, x - tipWidth / 2))}px`;
      tip.style.top = `${useBelow ? y + gap : y - gap - h}px`;
    }
    const selectedRow = tradeList.querySelector('.is-active');
    if (selectedRow) {
      const listBounds = tradeList.getBoundingClientRect(), rowBounds = selectedRow.getBoundingClientRect();
      if (rowBounds.bottom > listBounds.bottom) tradeList.scrollTop += rowBounds.bottom - listBounds.bottom;
    }
  };
  const open = index => { if (points[index]) onOpen(points[index].trade, points[index].rank); };
  function scheduleHide() {
    clearTimeout(hideTimer);
    hideTimer = setTimeout(() => {
      if (plot.contains(document.activeElement) || tip.matches(':hover')) return;
      tip.classList.remove('is-visible');
      tip.setAttribute('aria-hidden', 'true');
      tip.inert = true;
      guide?.setAttribute('visibility', 'hidden');
      markers.forEach((m, i) => {
        m.classList.remove('is-active');
        const mark = m.lastElementChild;
        if (mark.tagName.toLowerCase() === 'circle') mark.setAttribute('r', '5');
        else { mark.setAttribute('x', coords[i].x-4); mark.setAttribute('y', coords[i].y-4); mark.setAttribute('width', '8'); mark.setAttribute('height', '8'); }
      });
      active = -1;
    }, 180);
  }
  function draw(width, height) {
    if (disposed || !width || !height) return;
    const focusedIndex = markers.indexOf(document.activeElement);
    const left = 42, right = Math.max(left + 1, width - 10), top = 10, bottom = height - 10;
    const { min, max, ticks } = ticksFor(points.map(p => p.cumulative));
    const x = i => left + (i / Math.max(1, points.length)) * (right - left);
    const y = n => top + (max - n) / (max-min) * (bottom-top);
    coords = points.map((p,i) => ({ x: x(i+1), y: y(p.cumulative) }));
    chart.setAttribute('viewBox', `0 0 ${width} ${height}`);
    const vertices = [{x:x(0), y:y(0)}, ...coords];
    const line = vertices.map((p,i) => `${i ? 'L' : 'M'}${p.x},${p.y}`).join(' ');
    const fill = `${line} L${right},${y(0)} L${left},${y(0)} Z`;
    guide = svgEl('line', { class: 'b-equity__guide', x1: 0, x2: 0, y1: top, y2: bottom, visibility: 'hidden' });
    markers = points.map((p,i) => {
      const { x: px, y: py } = coords[i];
      const kind = !['WIN','LOSS'].includes(p.outcome) ? 'neutral' : p.outcome.toLowerCase();
      const mark = kind === 'loss' ? svgEl('rect', { x: px-4, y: py-4, width: 8, height: 8, rx: 1 }) : svgEl('circle', { cx: px, cy: py, r: 5 });
      const group = svgEl('g', { class: `b-equity__point is-${kind}`, tabindex: '0', role: 'button', 'aria-label': `${p.date || 'Date unavailable'}, ${p.trade.pair || 'trade'}, ${p.outcome}, ${p.value === null ? 'no result' : formatRealisedPnl(p.trade)}. Open trade.` },
        svgEl('circle', { cx:px, cy:py, r:14, class:'b-equity__hit' }), mark);
      group.addEventListener('pointerenter', event => { if (event.pointerType !== 'touch') activate(i); });
      group.addEventListener('pointerleave', event => { if (event.pointerType !== 'touch') scheduleHide(); });
      group.addEventListener('focus', () => activate(i));
      group.addEventListener('click', event => { event.stopPropagation(); activate(i); open(i); });
      group.addEventListener('keydown', event => {
        if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); open(i); }
        if (event.key === 'ArrowRight' || event.key === 'ArrowLeft') { event.preventDefault(); markers[Math.max(0, Math.min(points.length-1, i + (event.key === 'ArrowRight' ? 1 : -1)))]?.focus(); }
      });
      return group;
    });
    chart.replaceChildren(...ticks.flatMap(t => [
      svgEl('line', { x1:left, x2:right, y1:y(t), y2:y(t), class: t === 0 ? 'b-equity__zero' : 'b-equity__grid' }),
      svgEl('text', { x:left-8, y:y(t)+4, 'text-anchor':'end', class:'b-equity__tick' }, String(t)),
    ]), svgEl('path', { d:fill, class:'b-equity__area' }), svgEl('path', { d:line, class:'b-equity__line' }), guide, ...markers);
    const indices = [...new Set([0, Math.round((points.length-1)/3), Math.round((points.length-1)*2/3), points.length-1])];
    axis.replaceChildren(...indices.map(i => el('span', { text: points[i].date ? points[i].date.slice(5) : '—' })));
    if (focusedIndex >= 0) markers[focusedIndex]?.focus();
    else if (active >= 0) { const previous = active; active = -1; activate(previous); }
  }
  if (!points.length) {
    plot.append(el('p', { class:'b-equity__empty', text:'No trades match these filters yet.' }));
    chart.hidden = true;
  } else {
    draw(600, 270);
    // The hit circles around markers are the only hover targets; blank plot
    // space must not select the nearest point. A brief grace period lets the
    // pointer cross the gap to the interactive trade panel.
    tip.addEventListener('pointerenter', () => clearTimeout(hideTimer));
    tip.addEventListener('pointerleave', scheduleHide);
    plot.addEventListener('pointerleave', scheduleHide);
    plot.addEventListener('focusout', () => scheduleHide());
    if (typeof ResizeObserver === 'function') { observer = new ResizeObserver(([entry]) => draw(entry.contentRect.width, entry.contentRect.height)); observer.observe(plot); }
    else queueMicrotask(() => { if (plot.clientWidth && plot.clientHeight) draw(plot.clientWidth, plot.clientHeight); });
  }
  return { node: root, dispose() { disposed = true; clearTimeout(hideTimer); observer?.disconnect(); } };
}
