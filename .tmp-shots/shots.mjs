// Headless screenshots through the DevTools protocol, so the viewport is
// exactly what a phone gets (Chrome's --window-size has a ~500px floor).
import { spawn } from 'node:child_process';
import { writeFileSync, mkdirSync } from 'node:fs';
import { setTimeout as sleep } from 'node:timers/promises';

const CHROME = 'C:/Program Files/Google/Chrome/Application/chrome.exe';
const PORT = 9333;
const OUT = '.tmp-shots';
const BASE = 'http://127.0.0.1:8765/chart-note/demo.html';

mkdirSync(OUT, { recursive: true });

const chrome = spawn(CHROME, [
  '--headless=new', '--disable-gpu', '--hide-scrollbars', '--no-first-run',
  `--remote-debugging-port=${PORT}`,
  `--user-data-dir=${process.env.TEMP}\\cnshot-${Date.now()}`,
  'about:blank',
], { stdio: 'ignore' });

async function version() {
  for (let i = 0; i < 60; i += 1) {
    try {
      const res = await fetch(`http://127.0.0.1:${PORT}/json/version`);
      return await res.json();
    } catch { await sleep(250); }
  }
  throw new Error('chrome did not expose the debugging port');
}

class Client {
  constructor(url) {
    this.ws = new WebSocket(url);
    this.id = 0;
    this.pending = new Map();
    this.ready = new Promise((resolve) => { this.ws.onopen = resolve; });
    this.ws.onmessage = (event) => {
      const msg = JSON.parse(event.data);
      const slot = this.pending.get(msg.id);
      if (!slot) return;
      this.pending.delete(msg.id);
      if (msg.error) slot.reject(new Error(msg.error.message));
      else slot.resolve(msg.result);
    };
  }

  send(method, params = {}, sessionId) {
    const id = (this.id += 1);
    this.ws.send(JSON.stringify({ id, method, params, sessionId }));
    return new Promise((resolve, reject) => this.pending.set(id, { resolve, reject }));
  }
}

async function shoot({ name, width, height, dpr, mobile, url, setup }) {
  const client = new Client(broker.webSocketDebuggerUrl);
  await client.ready;

  const { targetId } = await client.send('Target.createTarget', { url: 'about:blank' });
  const { sessionId } = await client.send('Target.attachToTarget', { targetId, flatten: true });
  const call = (method, params) => client.send(method, params, sessionId);

  await call('Page.enable');
  await call('Emulation.setDeviceMetricsOverride', {
    width, height, deviceScaleFactor: dpr, mobile,
    screenWidth: width, screenHeight: height,
  });
  await call('Page.navigate', { url });
  await sleep(900);
  if (setup) {
    await call('Runtime.evaluate', { expression: setup, awaitPromise: true });
    await sleep(900);
  }
  const { data } = await call('Page.captureScreenshot', { format: 'png', captureBeyondViewport: false });
  writeFileSync(`${OUT}/${name}.png`, Buffer.from(data, 'base64'));
  await client.send('Target.closeTarget', { targetId });
  client.ws.close();
  console.log('shot', name);
}

const jobs = [
  { name: 'desktop', width: 1280, height: 820, dpr: 2, mobile: false, url: `${BASE}?open=1` },
  { name: 'phone', width: 390, height: 844, dpr: 3, mobile: true, url: `${BASE}?open=1` },
  {
    name: 'phone-typed', width: 390, height: 844, dpr: 3, mobile: true, url: BASE,
    setup: `
      (async () => {
        localStorage.setItem('yildirim.chartNote.recent', JSON.stringify(['BOS', 'لیکوییدیتی', 'FVG']));
        const canvas = document.querySelector('#chart');
        const box = canvas.getBoundingClientRect();
        canvas.dispatchEvent(new PointerEvent('pointerdown', {
          bubbles: true, clientX: box.left + box.width * 0.55, clientY: box.top + box.height * 0.45, button: 0,
        }));
        await new Promise((r) => setTimeout(r, 600));
        const input = document.querySelector('.cnx__input');
        input.value = 'شکست ساختار زیر ۱٫۰۸۴۰';
        input.dispatchEvent(new Event('input', { bubbles: true }));
      })()
    `,
  },
  { name: 'phone-tight', width: 390, height: 420, dpr: 3, mobile: true, url: `${BASE}?open=1` },
  { name: 'day', width: 1280, height: 820, dpr: 2, mobile: false, url: `${BASE}?open=1`, setup: `document.querySelector('#theme').click();` },
  { name: 'desktop-en', width: 1280, height: 820, dpr: 2, mobile: false, url: `${BASE}?open=1&lang=en` },
];

const broker = await version();
for (const job of jobs) {
  try { await shoot(job); } catch (error) { console.error(job.name, error.message); }
}
chrome.kill();
process.exit(0);
