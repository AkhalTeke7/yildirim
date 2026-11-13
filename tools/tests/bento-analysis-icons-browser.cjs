/** Real-browser regression for the shared dossier badges and Bento Analyze.
 * npm install --no-save --package-lock=false playwright-core @sparticuz/chromium
 * node tools/tests/bento-analysis-icons-browser.cjs
 * BENTO_PREVIEW_URL can point to an existing sample preview. All journal data
 * below is an explicit mock-phone fixture, never a product fallback.
 */
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const { chromium } = require('playwright-core');
let browser, server, page;

const date = (year, month, day) => `${year}-${String(month + 1).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
const now = new Date();
const date5 = date(now.getFullYear(), now.getMonth(), 5);
const date6 = date(now.getFullYear(), now.getMonth(), 6);
const date7 = date(now.getFullYear(), now.getMonth(), 7);
const fixture = [
  { id: 'gold', journal: 'live', pair: 'Gold / USD', outcome: 'WIN', direction: 'Long', pnl: '+12.50%', pnlValue: 12.5, risk: '5', strategy: 'Breakout', strategies: ['Breakout'], note: 'Morning setup', tags: 'london', journalDate: date5 },
  { id: 'silver', journal: 'live', pair: 'Silver / USD', outcome: 'LOSS', direction: 'Short', pnl: '-3.25%', pnlValue: -3.25, risk: '2', strategy: 'Range', strategies: ['Range'], note: 'Risk discipline', journalDate: date6 },
  { id: 'open', journal: 'live', pair: 'EUR / USD', outcome: 'OPEN', direction: 'Long', pnl: '+99%', pnlValue: 99, strategy: 'Breakout', strategies: ['Breakout'], note: 'Open plan', journalDate: date5 },
  { id: 'flat', journal: 'live', pair: 'Bitcoin / USD', outcome: 'BE', direction: 'Long', pnl: '0%', pnlValue: 0, strategy: 'Range', strategies: ['Range'], note: 'Flat exit', journalDate: date6 },
  { id: 'big', journal: 'live', pair: 'USD / JPY', outcome: 'WIN', direction: 'Long', pnl: '+12345.67%', pnlValue: 12345.67, strategy: 'Large', strategies: ['Large'], note: 'Large value', journalDate: date7 },
  { id: 'backtest', journal: 'backtest', pair: 'GBP / USD', outcome: 'LOSS', direction: 'Short', pnl: '-7%', pnlValue: -7, strategy: 'Range', strategies: ['Range'], note: 'Backtest discipline', journalDate: date5 },
  { id: 'historical', journal: 'live', pair: 'Oil / USD', outcome: 'WIN', direction: 'Long', pnl: '+5.5%', pnlValue: 5.5, strategy: 'Historical', strategies: ['Historical'], note: 'Earlier year', journalDate: date(now.getFullYear() - 1, now.getMonth(), 1) },
].map((trade) => ({ result: trade.outcome, tags: '', images: [], createdAt: new Date(`${trade.journalDate}T12:00:00`).getTime(), ...trade }));
const closed = new Set(['WIN', 'LOSS', 'BE']);

function rowsFor(params) {
  const days = Number(params.get('days')) || 0;
  const threshold = new Date(); threshold.setDate(threshold.getDate() - Math.max(0, days - 1));
  const since = days ? date(threshold.getFullYear(), threshold.getMonth(), threshold.getDate()) : '';
  return fixture.filter((trade) => {
    const journal = params.get('journal') || 'all';
    if (journal !== 'all' && trade.journal !== journal) return false;
    if (since && trade.journalDate < since) return false;
    if (params.get('pair') && trade.pair !== params.get('pair')) return false;
    if (params.get('outcome') && trade.outcome !== params.get('outcome')) return false;
    if (params.get('strategy') && !trade.strategies.includes(params.get('strategy'))) return false;
    const search = params.get('search') || '';
    const fields = { pair: trade.pair, note: trade.note, tag: trade.tags, tags: trade.tags,
      strategy: trade.strategies.join(' '), strategies: trade.strategies.join(' '),
      out: trade.outcome, outcome: trade.outcome, dir: trade.direction, direction: trade.direction, date: trade.journalDate };
    const whole = Object.values(fields).join(' ').toLowerCase();
    return (search.toLowerCase().match(/-?"[^"]*"|\S+/g) || []).every((raw) => {
      let value = raw.replace(/"/g, ''); const negate = value.startsWith('-') && value.length > 1;
      if (negate) value = value.slice(1);
      const [name, ...rest] = value.split(':');
      const field = rest.length && Object.hasOwn(fields, name) ? name : null;
      const needle = field ? rest.join(':') : value;
      if (!needle) return true;
      const hit = (field ? fields[field].toLowerCase() : whole).includes(needle);
      return negate ? !hit : hit;
    });
  });
}

function statsFor(rows) {
  const result = (outcome) => rows.filter((trade) => trade.outcome === outcome).length;
  const wins = result('WIN'), losses = result('LOSS'), breakeven = result('BE');
  const decided = rows.filter((trade) => closed.has(trade.outcome) && Number.isFinite(trade.pnlValue));
  const values = decided.map((trade) => trade.pnlValue);
  const net = values.reduce((sum, value) => sum + value, 0);
  const grossProfit = values.filter((value) => value > 0).reduce((a, b) => a + b, 0);
  const grossLoss = -values.filter((value) => value < 0).reduce((a, b) => a + b, 0);
  const chronological = [...rows].sort((a, b) => a.journalDate.localeCompare(b.journalDate));
  let balance = 0; const equity = [0];
  const daily = new Map();
  for (const trade of chronological) {
    const value = closed.has(trade.outcome) ? trade.pnlValue : 0;
    balance += value; equity.push(balance);
    const entry = daily.get(trade.journalDate) || { date: trade.journalDate, count: 0, pnl: 0 };
    entry.count++; entry.pnl += value; daily.set(trade.journalDate, entry);
  }
  function bucket(label, group) {
    const w = group.filter((trade) => trade.outcome === 'WIN').length;
    const l = group.filter((trade) => trade.outcome === 'LOSS').length;
    return { label, count: group.length, wins: w, losses: l, breakeven: group.filter((t) => t.outcome === 'BE').length,
      pnl: group.filter((t) => closed.has(t.outcome)).reduce((sum, t) => sum + t.pnlValue, 0), winRate: w + l ? Math.floor(w * 100 / (w + l)) : null };
  }
  function buckets(key) {
    const grouped = new Map();
    for (const trade of rows) for (const name of key(trade)) grouped.set(name, [...(grouped.get(name) || []), trade]);
    return [...grouped].map(([name, group]) => bucket(name, group));
  }
  const direction = (dir) => rows.filter((t) => t.direction.toLowerCase() === dir);
  const rate = (group) => {
    const w = group.filter((t) => t.outcome === 'WIN').length, l = group.filter((t) => t.outcome === 'LOSS').length;
    return w + l ? Math.floor(w * 100 / (w + l)) : null;
  };
  const long = direction('long'), short = direction('short');
  const pnlFor = (group) => group.filter((t) => closed.has(t.outcome)).reduce((sum, t) => sum + t.pnlValue, 0);
  const series = chronological.filter((t) => closed.has(t.outcome)).map((t) => ({ WIN: 'W', LOSS: 'L', BE: 'B' })[t.outcome]);
  const streaks = [];
  for (const code of series) {
    if (streaks.at(-1)?.code === code) streaks.at(-1).count++;
    else streaks.push({ code, count: 1 });
  }
  const extremes = [...decided].sort((a, b) => a.pnlValue - b.pnlValue);
  const extreme = (trade) => trade ? { id: trade.id, pair: trade.pair, date: trade.journalDate, pnl: trade.pnlValue } : null;
  return { totalTrades: rows.length, tradeIds: rows.map((trade) => trade.id), trades: wins + losses + breakeven, wins, losses, breakeven,
    net, grossProfit, grossLoss, winRate: rate(rows), profitFactor: grossLoss ? grossProfit / grossLoss : null,
    expectancy: values.length ? net / values.length : null, avgR: values.length ? 2.75 : null, rTrades: values.length,
    equity, daily: [...daily.values()], best: extreme(extremes.at(-1)), worst: extreme(extremes[0]), maxDrawdown: 3.25,
    longCount: long.length, shortCount: short.length, longWinRate: rate(long), shortWinRate: rate(short), longPnl: pnlFor(long), shortPnl: pnlFor(short),
    strategyBuckets: buckets((t) => t.strategies), pairBuckets: buckets((t) => [t.pair]),
    weekdayBuckets: buckets((t) => [new Date(`${t.journalDate}T12:00:00`).toLocaleString('en', { weekday: 'short' })]),
    sessionBuckets: rows.length ? [bucket('London', rows)] : [], histogram: values.length ? [1, 0, 0, 1, 0, 0, 0, 2] : [],
    outcomeStreaks: streaks, currentStreak: streaks.length ? `${streaks.at(-1).count}× ${streaks.at(-1).code} now` : '—',
    bestWinStreak: Math.max(0, ...streaks.filter((s) => s.code === 'W').map((s) => s.count)),
    worstLossStreak: Math.max(0, ...streaks.filter((s) => s.code === 'L').map((s) => s.count)),
  };
}

async function main() {
  let base = process.env.BENTO_PREVIEW_URL;
  if (!base) {
    base = 'http://127.0.0.1:18088';
    server = spawn(process.execPath, ['tools/preview-dashboard.mjs'], { env: { ...process.env, PORT: '18088' }, stdio: ['ignore', 'pipe', 'inherit'] });
    await new Promise((resolve, reject) => {
      const timeout = setTimeout(() => reject(Error('Preview startup timed out')), 15000);
      server.stdout.on('data', (data) => { if (String(data).includes('serving ')) { clearTimeout(timeout); resolve(); } });
      server.once('error', reject);
      server.once('exit', (code) => { clearTimeout(timeout); reject(Error(`Preview exited ${code}`)); });
    });
  }
  const { default: binary } = await import('@sparticuz/chromium');
  browser = await chromium.launch({ executablePath: await binary.executablePath(), args: binary.args, headless: true });
  page = await browser.newPage({ viewport: { width: 1440, height: 1000 }, reducedMotion: 'reduce' });
  const errors = [], requests = [];
  page.on('pageerror', (error) => errors.push(error.stack || error.message));
  let releaseSlow, markSlow;
  const slowStarted = new Promise((resolve) => { markSlow = resolve; });
  await page.route('**/api/journal/stats**', async (route) => {
    const params = new URL(route.request().url()).searchParams;
    requests.push(Object.fromEntries(params));
    if (params.get('search') === 'slow') { await new Promise((resolve) => { releaseSlow = resolve; markSlow(); }); }
    await route.fulfill({ json: statsFor(rowsFor(params)) });
  });
  await page.route('**/api/journal/trades**', (route) => route.request().method() === 'GET'
    ? route.fulfill({ json: { trades: fixture } }) : route.continue());
  await page.route('**/api/journal/folders**', (route) => route.fulfill({ json: { folders: [
    { id: 'live', name: 'Live' }, { id: 'backtest', name: 'Backtest' },
  ] } }));
  await page.route('**/api/journal/pairs**', (route) => route.fulfill({ json: { pairs: [...new Set(fixture.map((t) => t.pair))] } }));
  await page.route('**/api/journal/strategies**', (route) => route.fulfill({ json: { strategies: ['Breakout', 'Range', 'Large'] } }));
  const waitForQuery = (key, value) => page.waitForResponse((response) => {
    const url = new URL(response.url()); return url.pathname === '/api/journal/stats' && (url.searchParams.get(key) || '') === value;
  });
  const settled = () => page.waitForFunction(() => document.querySelector('.b-analysis-page') && !document.querySelector('.b-analysis-page').hasAttribute('aria-busy'));
  const clickQuery = async (locator, key, value) => { const response = waitForQuery(key, value); await locator.click(); await response; await settled(); };
  const selectQuery = async (name, value) => { const response = waitForQuery(name.toLowerCase(), value); await page.getByLabel(name, { exact: true }).selectOption(value); await response; await settled(); };
  const searchQuery = async (value) => { const response = waitForQuery('search', value); await page.getByLabel('Search trades').fill(value); await response; await settled(); };
  const calendarDay = (day) => page.locator('.b-calendar__day').filter({ has: page.locator(`span:text-is("${day}")`) });
  const closeSheet = async () => { await page.locator('.b-sheet:visible').getByRole('button', { name: 'Close', exact: true }).first().click(); await page.locator('.b-sheet:visible').waitFor({ state: 'hidden' }); };

  await page.goto(`${base}/bento.html#/analysis`);
  await page.waitForSelector('.b-analysis-overview');
  assert.equal(requests[0].journal, 'live');
  assert.equal(requests[0].days, undefined, 'phone Analyze defaults to all time');
  assert.equal(await page.locator('.b-analysis-hero__value').innerText(), '+12360.42%');
  assert.equal(await page.locator('.b-analysis-metric').filter({ hasText: 'Win rate' }).locator('strong').innerText(), '75%');
  assert.equal(await page.locator('.b-analysis-metric').filter({ hasText: 'Average R' }).locator('strong').innerText(), '2.75×');
  assert.equal(await page.locator('.b-analysis-hero .b-spark').count(), 1);
  const scope = page.locator('.b-analysis-scope__row');
  await clickQuery(scope.nth(0).getByRole('button', { name: '30D', exact: true }), 'days', '30');
  assert.equal(await page.locator('.b-analysis-hero__value').innerText(), '+12354.92%');
  assert.equal(await page.locator('.b-analysis-metric').filter({ hasText: 'Win rate' }).locator('strong').innerText(), '66%');
  await clickQuery(scope.nth(0).getByRole('button', { name: 'ALL', exact: true }), 'days', '');
  assert.equal(await page.locator('.b-analysis-hero__value').innerText(), '+12360.42%');
  const ring = await page.evaluate(async () => {
    const { donut } = await import('/js/bento/kit.js');
    const circle = donut(25).querySelectorAll('circle')[1];
    const length = Number(circle.getAttribute('stroke-dasharray').split(' ')[0]);
    return length / (2 * Math.PI * 40);
  });
  assert(Math.abs(ring - .25) < .001, `25% donut rendered ${ring}`);

  await page.getByRole('tab', { name: 'Calendar' }).click();
  assert.equal(await page.locator('.b-analysis-calendar-summary .b-tile').first().locator('strong').innerText(), '+12354.92%');
  assert.match(await calendarDay(5).getAttribute('aria-label'), /\+12\.50%, 2 trades/);
  assert.equal(await calendarDay(7).locator('small').innerText(), '+12.3k%');
  assert.match(await calendarDay(7).getAttribute('aria-label'), /\+12345\.67%/);
  await calendarDay(5).click();
  let sheet = page.locator('.b-sheet:visible');
  assert((await sheet.innerText()).includes('Gold / USD'));
  assert((await sheet.innerText()).includes('EUR / USD'));
  assert(!(await sheet.innerText()).includes('GBP / USD'));
  assert(!(await sheet.innerText()).includes('+99.00%'), 'open projected PnL is not realised');
  assert((await sheet.innerText()).includes('+12.50%'));
  await closeSheet();

  // Seven narrow columns must fit; the day and result occupy separate lines even
  // when the browser's text size is enlarged. Values retain full accessible text.
  await page.addStyleTag({ content: '.b-analysis-calendar-card .b-calendar__day > span:first-child { font-size: 15px !important } .b-analysis-calendar-card .b-calendar__day > small { font-size: 13px !important }' });
  for (const width of [320, 360, 390, 600, 720, 768, 1024, 1440, 2560]) {
    await page.setViewportSize({ width, height: 1000 });
    const failures = await page.evaluate(() => {
      const grid = document.querySelector('.b-calendar').getBoundingClientRect();
      return [...document.querySelectorAll('.b-calendar__day:not(.b-calendar__day--empty)')].flatMap((cell) => {
        const box = cell.getBoundingClientRect(), day = cell.querySelector('span:first-child')?.getBoundingClientRect(), pnl = cell.querySelector('small')?.getBoundingClientRect();
        const errors = [];
        if (box.left < grid.left - .5 || box.right > grid.right + .5) errors.push('cell outside grid');
        if (day && pnl && day.bottom > pnl.top + .5) errors.push('day overlaps PnL');
        if (pnl && pnl.bottom > box.bottom + .5) errors.push('PnL outside cell');
        return errors;
      });
    });
    assert.deepEqual(failures, [], `calendar ${width}px`);
    assert(await page.locator('.b-app').evaluate((el) => el.scrollWidth <= el.clientWidth + 2), `app overflow at ${width}px`);
    const metricStyle = await page.locator('.b-analysis-calendar-summary .b-analysis-metric__value').first().evaluate((node) => {
      const style = getComputedStyle(node); return { whiteSpace: style.whiteSpace, overflow: style.overflow, title: node.title };
    });
    assert.deepEqual(metricStyle, { whiteSpace: 'nowrap', overflow: 'hidden', title: '+12354.92%' }, `month value stays on one line at ${width}px`);
  }
  await page.setViewportSize({ width: 390, height: 1000 });
  if (process.env.BENTO_SCREENSHOTS) await page.screenshot({ path: `${process.env.BENTO_SCREENSHOTS}/analysis-calendar-390.png`, fullPage: true });
  const monthText = await page.locator('.b-analysis-calendar-header strong').innerText();
  await page.getByRole('button', { name: 'Previous month', exact: true }).click();
  assert.notEqual(await page.locator('.b-analysis-calendar-header strong').innerText(), monthText);
  assert.equal(await page.locator('.b-calendar__day--today').count(), 0);
  assert.equal(await page.evaluate(() => document.activeElement?.getAttribute('aria-label')), 'Previous month');
  await page.getByRole('button', { name: 'Next month', exact: true }).click();
  assert.equal(await page.locator('.b-analysis-calendar-header strong').innerText(), monthText);

  // The day sheet must use the same scope and filters as the phone statistics.
  await page.setViewportSize({ width: 1440, height: 1000 });
  await clickQuery(scope.nth(1).getByRole('button', { name: 'All', exact: true }), 'journal', 'all');
  await calendarDay(5).click(); sheet = page.locator('.b-sheet:visible');
  assert((await sheet.innerText()).includes('GBP / USD'));
  assert((await sheet.innerText()).includes('+5.50%'));
  await closeSheet();
  await selectQuery('Pair', 'GBP / USD');
  await selectQuery('Outcome', 'LOSS');
  await selectQuery('Strategy', 'Range');
  await searchQuery('discipline');
  await calendarDay(5).click(); sheet = page.locator('.b-sheet:visible');
  const filtered = await sheet.innerText();
  assert(filtered.includes('GBP / USD') && filtered.includes('-7.00%'));
  assert(!filtered.includes('Gold / USD') && !filtered.includes('EUR / USD'));
  await closeSheet();

  await selectQuery('Pair', '');
  await selectQuery('Outcome', 'OPEN');
  await selectQuery('Strategy', 'Breakout');
  await searchQuery('');
  await clickQuery(scope.nth(1).getByRole('button', { name: 'Live', exact: true }), 'journal', 'live');
  await calendarDay(5).click(); sheet = page.locator('.b-sheet:visible');
  assert((await sheet.innerText()).includes('EUR / USD'));
  assert((await sheet.innerText()).includes('+0.00%'));
  assert(!(await sheet.innerText()).includes('+99.00%'));
  await closeSheet();

  await selectQuery('Outcome', '');
  await selectQuery('Strategy', '');
  // This query has phone-specific field and exclusion tokens; a local substring
  // guess cannot reproduce it. The day sheet must honor the returned trade IDs.
  await searchQuery('tag:london -news');
  await calendarDay(5).click(); sheet = page.locator('.b-sheet:visible');
  const fieldSearch = await sheet.innerText();
  assert(fieldSearch.includes('Gold / USD') && fieldSearch.includes('+12.50%'));
  assert(!fieldSearch.includes('EUR / USD'));
  await closeSheet();
  const search = page.getByLabel('Search trades');
  await search.fill('slow'); await slowStarted;
  const newer = waitForQuery('search', 'Gold');
  await search.fill('Gold'); await newer; await settled();
  releaseSlow();
  await page.waitForTimeout(200);
  assert.equal(await search.inputValue(), 'Gold');
  assert.equal(await page.evaluate(() => document.activeElement?.getAttribute('aria-label')), 'Search trades');
  await page.getByRole('tab', { name: 'Overview' }).click();
  assert.equal(await page.locator('.b-analysis-hero__value').innerText(), '+12.50%');
  await searchQuery('no-such-pair');
  assert.equal(await page.locator('.b-analysis-metric').filter({ hasText: 'Average R' }).locator('strong').innerText(), '—');
  assert(await page.getByText('No equity points yet.', { exact: true }).isVisible());
  await page.getByRole('tab', { name: 'Breakdown' }).click();
  assert(await page.getByText('No strategy results yet.', { exact: true }).isVisible());
  assert(await page.getByText('No decided trades yet.', { exact: true }).isVisible());
  assert.equal(await page.locator('.b-streak__cell').count(), 0);
  await page.getByRole('tab', { name: 'Calendar' }).click();
  assert.equal(await page.locator('.b-calendar__day small').count(), 0, 'an empty report has no fabricated days');

  await page.goto(`${base}/bento.html#/analysis/patterns`);
  await page.getByRole('tab', { name: 'Breakdown', selected: true }).waitFor();
  await page.goto(`${base}/bento.html#/analysis/outcomes`);
  await page.getByRole('tab', { name: 'Overview', selected: true }).waitFor();
  const badgeAudit = await page.evaluate(async () => {
    const { icon } = await import('/js/bento/icons.js');
    const { iconBadgeStyle } = await import('/js/bento/icon-badge.js');
    const names = ['calendar', 'clock', 'target', 'sun', 'text', 'alert'];
    return names.map((name) => {
      const svg = icon(name, 20), style = iconBadgeStyle(name);
      return { ...style, hidden: svg.getAttribute('aria-hidden'), shapes: svg.querySelectorAll('.b-icon-badge__shape').length,
        glyphs: svg.querySelectorAll('.b-icon-badge__glyph path').length, bare: icon(name, 20, { bare: true }).classList.contains('b-icon-badge') };
    });
  });
  assert.equal(new Set(badgeAudit.map((item) => item.shape)).size, 5);
  for (const item of badgeAudit) assert(item.hidden === 'true' && item.shapes > 0 && item.glyphs > 0 && !item.bare);
  const luminance = (hex) => {
    const values = hex.slice(1).match(/../g).map((part) => parseInt(part, 16) / 255).map((x) => x <= .04045 ? x / 12.92 : ((x + .055) / 1.055) ** 2.4);
    return .2126 * values[0] + .7152 * values[1] + .0722 * values[2];
  };
  for (const item of badgeAudit) {
    const a = luminance(item.background), b = luminance(item.ink);
    assert((Math.max(a, b) + .05) / (Math.min(a, b) + .05) >= 4.5, `badge contrast: ${JSON.stringify(item)}`);
  }
  for (const route of ['markets', 'alerts', 'journal', 'settings', 'checklist', 'ai']) {
    await page.goto(`${base}/bento.html#/${route}`);
    await page.waitForSelector(`.b-route-view--${route}`);
    assert(await page.locator('.b-icon-badge').count() > 0, `${route} has dossier badges`);
  }
  const exerciseStar = async (skin) => {
    await page.getByRole('button', { name: 'Select candle interval', exact: true }).click();
    const row = page.locator('.chart-interval-item').filter({ has: page.locator('.chart-interval-item__label:text-is("15M")') });
    const star = row.locator('.chart-interval-item__star');
    const colors = () => row.evaluate((item) => ({
      background: getComputedStyle(item.querySelector('.b-icon-badge__shape')).fill,
      glyph: getComputedStyle(item.querySelector('.b-icon-badge__glyph path')).fill,
    }));
    const expectColors = async (expected, message) => {
      // Chromium may report the old computed fill until the next frame after a
      // class change. Wait for the rendered state, then assert both colours.
      await page.waitForFunction((fill) => {
        const item = [...document.querySelectorAll('.chart-interval-item')]
          .find((node) => node.querySelector('.chart-interval-item__label')?.textContent === '15M');
        const glyph = item?.querySelector('.b-icon-badge__glyph path');
        return glyph && getComputedStyle(glyph).fill === fill;
      }, expected.glyph, { timeout: 2000 });
      assert.deepEqual(await colors(), expected, message);
    };
    await row.waitFor();
    assert.equal(await star.getAttribute('aria-pressed'), 'false', `${skin}: initially unstarred`);
    await expectColors({ background: 'rgb(255, 167, 131)', glyph: 'rgba(0, 0, 0, 0)' });
    await star.click();
    await row.locator('.chart-interval-item__star-glyph.is-on').waitFor();
    assert.equal(await star.getAttribute('aria-pressed'), 'true');
    await expectColors({ background: 'rgb(255, 167, 131)', glyph: 'rgb(53, 21, 15)' }, `${skin}: selection fills the star, not its badge`);
    await star.click();
    // Wait for the actual glyph update, not just a matching accessible name:
    // the browser can expose the new button label before its next paint.
    await row.locator('.chart-interval-item__star-glyph.is-off:not(.is-on)').waitFor();
    assert.equal(await star.getAttribute('aria-pressed'), 'false');
    assert.equal(await star.getAttribute('aria-label'), 'Add 15M to favourites');
    await expectColors({ background: 'rgb(255, 167, 131)', glyph: 'rgba(0, 0, 0, 0)' }, `${skin}: outline restores cleanly`);
  };
  await page.evaluate(() => localStorage.setItem('yildirim.chart.starredIntervals', '[]'));
  await page.goto(`${base}/bento.html#/markets`);
  await page.waitForSelector('.b-route-view--markets');
  await exerciseStar('Bento');
  await page.goto(`${base}/#/markets`);
  await page.waitForSelector('.chart-tool-sidebar svg.b-icon-badge');
  assert(await page.locator('.chart-tool-sidebar svg.b-icon-badge').count() > 3, 'Classic shares the icon artwork without switching its layout');
  await exerciseStar('Classic');
  assert.match(await page.title(), /Desktop Mode/);
  assert.deepEqual(errors, []);
  console.log('OK - shared high-contrast organic badges, Classic and Bento routes, accurate Analyze filters/day sheets, empty states, races, tabs, donut, and calendar at nine widths');
}
main().catch(async (error) => {
  console.error(error);
  if (page) await page.screenshot({ path: '/tmp/bento-analysis-icons-failure.png', fullPage: true }).catch(() => {});
  process.exitCode = 1;
}).finally(async () => { await browser?.close(); server?.kill(); });
