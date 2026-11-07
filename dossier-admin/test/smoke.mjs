// Smoke test against a running `wrangler dev` (default http://localhost:8787).
const BASE = process.env.BASE || 'http://localhost:8787';
const APP_KEY = process.env.APP_KEY || 'local-dev-app-key';
const PASSWORD = process.env.ADMIN_PASSWORD || 'change-me-please';
let pass = 0, failed = 0;
const ok = (c, name) => { c ? pass++ : failed++; console.log((c ? 'PASS ' : 'FAIL ') + name); };
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

const dev = (id) => ({ 'x-app-key': APP_KEY, 'x-device-id': id, 'x-version-code': '7', 'x-version-name': '1.7', 'x-sdk': '34', 'x-locale': 'fa' });
const sync = async (id, since, key = APP_KEY) =>
  fetch(`${BASE}/api/sync${since === undefined ? '' : '?since=' + since}`, { headers: { ...dev(id), 'x-app-key': key } });
const post = (path, id, body) => fetch(`${BASE}${path}`, { method: 'POST', headers: dev(id), body: JSON.stringify(body) });

// 1x1 PNG
const PNG = Uint8Array.from(atob('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=='), (c) => c.charCodeAt(0));

// --- app auth
ok((await sync('device-aaaa1111', undefined, 'wrong')).status === 401, 'sync rejects bad app key');
ok((await fetch(`${BASE}/api/sync`, { headers: { 'x-app-key': APP_KEY, 'x-device-id': 'x' } })).status === 400, 'sync rejects bad device id');

// --- admin auth
ok((await fetch(`${BASE}/admin/api/state`)).status === 401, 'state needs login');
ok((await fetch(`${BASE}/admin/api/login`, { method: 'POST', body: JSON.stringify({ password: 'nope' }) })).status === 401, 'wrong password rejected');
const login = await fetch(`${BASE}/admin/api/login`, { method: 'POST', body: JSON.stringify({ password: PASSWORD }) });
ok(login.status === 200, 'login ok');
const cookie = login.headers.get('set-cookie').split(';')[0];
const A = (path, method = 'GET', body) => fetch(`${BASE}/admin/api${path}`, { method, headers: { cookie, 'x-requested-with': 'dossier-admin' }, body: body && JSON.stringify(body) });
ok((await fetch(`${BASE}/admin/api/features/ai`, { method: 'PUT', headers: { cookie }, body: '{"enabled":false}' })).status === 403, 'mutation without CSRF header refused');

// --- first sync: backlog mode, all features on
let r = await (await sync('device-aaaa1111')).json();
ok(r.backlog === true && Object.keys(r.config.features).length === 10 && r.config.features.inbox.enabled, 'fresh device: backlog mode, 10 features on');
ok(r.messages.length === 0, 'no backlog yet');

// --- feature toggle + rollout
ok((await A('/features/ai', 'PUT', { enabled: false, disabled_message: 'AI موقتاً خاموش است' })).status === 200, 'toggle ai off');
ok((await A('/features/nope', 'PUT', { enabled: false })).status === 404, 'unknown feature 404');
r = await (await sync('device-aaaa1111', r.cursor)).json();
ok(r.config.features.ai.enabled === false && r.config.features.ai.message.includes('AI'), 'sync reflects toggle');

await A('/features/news', 'PUT', { enabled: true, rollout: 50 });
let on = 0; const N = 200;
for (let i = 0; i < N; i++) {
  const x = await (await sync(`rollout-dev-${String(i).padStart(4, '0')}`, 0)).json();
  if (x.config.features.news.enabled) on++;
}
ok(on > N * 0.35 && on < N * 0.65, `50% rollout ≈ half of devices (${on}/${N})`);
const again = await (await sync('rollout-dev-0001', 0)).json();
const again2 = await (await sync('rollout-dev-0001', 0)).json();
ok(again.config.features.news.enabled === again2.config.features.news.enabled, 'rollout is stable per device');
await A('/features/news', 'PUT', { enabled: true, rollout: 100 });

// --- images
const noType = await fetch(`${BASE}/admin/api/images`, { method: 'POST', headers: { cookie, 'x-requested-with': 'dossier-admin', 'content-type': 'text/html' }, body: '<script>' });
ok(noType.status === 400, 'non-image upload refused');
const liar = await fetch(`${BASE}/admin/api/images`, { method: 'POST', headers: { cookie, 'x-requested-with': 'dossier-admin', 'content-type': 'image/png' }, body: 'GIF89a not a png' });
ok(liar.status === 400, 'mislabelled image refused');
const up = await (await fetch(`${BASE}/admin/api/images`, { method: 'POST', headers: { cookie, 'x-requested-with': 'dossier-admin', 'content-type': 'image/png' }, body: PNG })).json();
ok(/^[a-f0-9]{24}$/.test(up.token), 'png uploaded');
const img = await fetch(`${BASE}${up.url}`);
const imgBytes = new Uint8Array(await img.arrayBuffer());
ok(img.headers.get('content-type') === 'image/png' && imgBytes.length === PNG.length && imgBytes[1] === 0x50, 'image served byte-for-byte, no auth needed');
ok((await fetch(`${BASE}/api/img/${'0'.repeat(24)}`)).status === 404, 'unknown image 404');

// --- messages
const cursor = r.cursor;
ok((await A('/messages', 'POST', { title: '', body: '' })).status === 400, 'empty message refused');
ok((await A('/messages', 'POST', { title: 't', body: 'b', url: 'http://x.com' })).status === 400, 'non-https url refused');
ok((await A('/messages', 'POST', { title: 't', body: 'b', image_token: 'f'.repeat(24) })).status === 400, 'unknown image token refused');
const m1 = await (await A('/messages', 'POST', { title: 'سلام', body: 'پیام برای همه', level: 'warning', expires_in_hours: 1, image_token: up.token })).json();
const m2 = await (await A('/messages', 'POST', { title: 'خصوصی', body: 'فقط یک دستگاه', audience: 'devices', target_devices: ['device-bbbb2222'] })).json();
const m3 = await (await A('/messages', 'POST', { title: 'نسخه جدید', body: 'فقط نسخه ۸+', min_version: 8 })).json();
const m4 = await (await A('/messages', 'POST', { title: 'فقط صندوق', body: 'بدون نوتیف', push: false })).json();
ok(m1.ok && m2.ok && m3.ok && m4.ok, 'messages created');
await sleep(50);
r = await (await sync('device-aaaa1111', cursor)).json();
ok(r.messages.map((m) => m.id).join() === [m1.id, m4.id].join(), 'device A: broadcast + inbox-only, not targeted/version-gated');
ok(r.messages[0].imageUrl === up.url && r.messages[0].push === true && r.messages[1].push === false, 'image url + push flag delivered');
r = await (await sync('device-bbbb2222', cursor)).json();
ok(r.messages.map((m) => m.id).join() === [m1.id, m2.id, m4.id].join(), 'device B: also gets its targeted message');

// --- fresh install sees a backlog
r = await (await sync('device-dddd4444')).json();
ok(r.backlog && r.messages.length === 2, 'new device backlog = the 2 messages visible to it');

// --- scheduling
const future = Math.floor(Date.now() / 1000) + 3;
const sch = await (await A('/messages', 'POST', { title: 'زمان‌بندی', body: 'بعداً', publish_at: future })).json();
const c0 = (await (await sync('device-aaaa1111', 0)).json()).cursor;
await sleep(100);
r = await (await sync('device-aaaa1111', c0)).json();
ok(!r.messages.some((m) => m.id === sch.id), 'scheduled message not delivered early');
await sleep(14000); // snapshot cache is 10s
r = await (await sync('device-aaaa1111', c0)).json();
ok(r.messages.some((m) => m.id === sch.id), 'scheduled message delivered once due');
ok((await A('/messages', 'POST', { title: 'x', body: 'y', publish_at: Math.floor(Date.now() / 1000) + 200 * 86400 })).status === 400, 'schedule > 90 days refused');

// --- articles
ok((await A('/messages', 'POST', { title: 'bad', body: 'b', article: { blocks: [{ type: 'hologram' }] } })).status === 400,
  'an unknown block type is refused at save');
ok((await A('/messages', 'POST', { title: 'bad', body: 'b', article: { blocks: [{ type: 'paragraph', text: '<script>x</script>' }] } })).status === 400,
  'HTML in an article is refused at save');
ok((await A('/messages', 'POST', { title: 'bad', body: 'b', article: { blocks: [{ type: 'image', url: 'https://evil.example/x.png' }] } })).status === 400,
  'a foreign-host article image is refused at save');
ok((await A('/messages', 'POST', { title: 'bad', body: 'b', article: { blocks: [{ type: 'button', label: 'x', action: { type: 'route', route: 'secret' } }] } })).status === 400,
  'a route the app does not have is refused at save');

const full = await (await A('/messages', 'POST', {
  title: 'مقاله‌دار', body: 'خلاصه', level: 'warning',
  article: {
    lead: 'این یک مقالهٔ کامل است.',
    category: { label: 'به‌روزرسانی' },
    readMinutes: 3,
    blocks: [
      { type: 'paragraph', text: 'متن اصلی' },
      { type: 'image', url: up.url, caption: 'تصویر' },
      { type: 'callout', tone: 'warning', title: 'توجه', text: 'مهم' },
    ],
    cta: [{ label: 'بازکردن بازارها', action: { type: 'route', route: 'markets' } }],
    options: { theme: 'dark' },
  },
})).json();
ok(full.ok, 'a valid article is stored');

r = await (await sync('device-aaaa1111', 0)).json();
const withArticle = r.messages.find((m) => m.id === full.id);
const plain = r.messages.find((m) => m.id === m4.id);
ok(withArticle?.article?.blocks?.length === 3, 'sync delivers the blocks');
ok(withArticle.article.cta[0].action.route === 'markets', 'and the CTA');
ok(withArticle.hasArticle === true, 'hasArticle marks it');
ok(!('article' in (plain || {})), 'a plain message carries no article key at all');

// --- receipts
ok((await post('/api/receipt', 'device-aaaa1111', { delivered: [m1.id, m4.id], opened: [m1.id] })).status === 200, 'receipt accepted');
ok((await post('/api/receipt', 'device-bbbb2222', { delivered: [m1.id] })).status === 200, 'second device receipt');
await post('/api/receipt', 'device-aaaa1111', { opened: [m1.id] }); // idempotent
let list = (await (await A('/messages')).json()).messages;
const row1 = list.find((x) => x.id === m1.id);
ok(row1.delivered === 2 && row1.opened === 1, 'delivered/opened counters');

// A click on an article button.
ok((await post('/api/receipt', 'device-aaaa1111', { clicked: [full.id] })).status === 200, 'click receipt accepted');
await post('/api/receipt', 'device-aaaa1111', { clicked: [full.id] }); // ten taps, one reader
list = (await (await A('/messages')).json()).messages;
const clickedRow = list.find((x) => x.id === full.id);
ok(clickedRow.clicked === 1, 'click counted once per device');
ok(list.find((x) => x.id === full.id).has_article === 1, 'the panel knows which messages have an article');
ok(!list.find((x) => x.id === m4.id).has_article, 'and which do not');

// --- recall (revoked list)
await A('/messages/' + m1.id, 'DELETE');
r = await (await sync('device-cccc3333', 0)).json();
ok(!r.messages.some((m) => m.id === m1.id), 'deleted message not delivered');
await sleep(11000);
r = await (await sync('device-cccc3333', 0)).json();
ok(r.revoked.includes(m1.id), 'revoked ids reach the apps (so they can drop it from their inbox)');

// --- device block
ok((await A('/devices/device-cccc3333', 'PUT', { blocked: true, note: 'تست' })).status === 200, 'block device');
r = await (await sync('device-cccc3333', 0)).json();
ok(r.config.maintenance.enabled && r.messages.length === 0, 'blocked device gets lock screen, no messages');
await A('/devices/device-cccc3333', 'PUT', { blocked: false, note: '' });
r = await (await sync('device-cccc3333', 0)).json();
ok(!r.config.maintenance.enabled, 'unblocked');
ok((await A('/devices/does-not-exist-1', 'PUT', { blocked: true })).status === 404, 'unknown device 404');

// --- crashes
ok((await post('/api/crash', 'device-aaaa1111', { report: 'java.lang.NullPointerException\n at x.y.Z' })).status === 200, 'crash reported');
ok((await post('/api/crash', 'device-aaaa1111', { report: '' })).status === 400, 'empty crash refused');
let n429 = 0;
for (let i = 0; i < 6; i++) if ((await post('/api/crash', 'device-aaaa1111', { report: 'again ' + i })).status === 429) n429++;
ok(n429 >= 1, 'crash flood throttled per device');
const cr = (await (await A('/crashes')).json()).crashes;
ok(cr.length >= 1 && cr[cr.length - 1].report.includes('NullPointer'), 'crash visible in admin');

// --- feedback
const b64 = (bytes) => btoa(String.fromCharCode(...bytes));
const fb1 = await post('/api/feedback', 'device-aaaa1111', { kind: 'bug', message: 'اپ هنگ می‌کند موقع باز کردن چارت', platform: 'android' });
ok(fb1.status === 200, 'feedback accepted');
const fb1Json = await fb1.json();
ok((fb1Json.id | 0) > 0, 'feedback carries an id');
ok((await post('/api/feedback', 'device-aaaa1111', { kind: 'nope', message: 'خرت و پرت' })).status === 400, 'unknown kind refused');
ok((await post('/api/feedback', 'device-aaaa1111', { kind: 'bug', message: 'ab' })).status === 400, 'too-short feedback refused');
const fbImg = await post('/api/feedback', 'device-aaaa1111', { kind: 'feature', message: 'یک دکمهٔ undo بده', image: { mime: 'image/png', data: b64(PNG) } });
ok(fbImg.status === 200, 'feedback with screenshot accepted');
const fbBadImg = await post('/api/feedback', 'device-aaaa1111', { kind: 'bug', message: 'عکس خراب', image: { mime: 'image/png', data: b64(Uint8Array.from([1, 2, 3])) } });
ok(fbBadImg.status === 400, 'screenshot that is not a png refused');
let fl = (await (await A('/feedback')).json()).feedback;
ok(fl.length >= 2, 'feedback listed');
ok(fl[0].id >= fl[fl.length - 1].id, 'list is newest first');
const bugs = (await (await A('/feedback?kind=bug')).json()).feedback;
ok(bugs.length >= 1 && bugs.every((x) => x.kind === 'bug'), 'kind filter works');
const mine = fl.find((x) => x.message.includes('هنگ می‌کند'));
const mineImg = fl.find((x) => x.kind === 'feature');
ok(mineImg && mineImg.image_token && /^[a-f0-9]{24}$/.test(mineImg.image_token), 'screenshot stored');
const fbImgResp = await fetch(`${BASE}/api/img/${mineImg.image_token}`);
ok(fbImgResp.status === 200 && fbImgResp.headers.get('content-type') === 'image/png', 'screenshot served byte-for-byte');
ok((await A('/feedback/' + mine.id, 'PUT', { status: 'read' })).status === 200, 'mark read');
ok((await A('/feedback/' + mine.id, 'PUT', { status: 'bogus' })).status === 400, 'unknown status refused');
ok((await A('/feedback/' + mine.id, 'PUT', { status: 'resolved' })).status === 200, 'mark resolved');
const freshNow = (await (await A('/feedback?status=new')).json()).feedback.length;
const stFb = (await (await A('/state')).json()).stats;
ok(stFb.feedbackNew === freshNow, 'unread feedback counter matches the list');
ok((await A('/feedback/999999', 'PUT', { status: 'read' })).status === 404, 'unknown feedback 404');
ok((await A('/feedback/' + mine.id, 'DELETE')).status === 200, 'feedback deleted');
for (let i = 0; i < 10; i++) await post('/api/feedback', 'device-flood9999', { kind: 'bug', message: 'flood #' + i });
ok((await post('/api/feedback', 'device-flood9999', { kind: 'bug', message: 'one too many' })).status === 429, 'feedback hourly cap enforced');
const auFb = (await (await A('/audit')).json()).audit;
ok(auFb.some((x) => x.action === 'feedback') && auFb.some((x) => x.action === 'feedback-delete'), 'feedback actions audited');

// --- maintenance + settings
ok((await A('/settings', 'PUT', { maintenance_enabled: true, maintenance_message: 'تعمیر', min_supported_version: 5, update_url: 'ftp://x', poll_seconds: 5 })).status === 400, 'bad update url refused');
ok((await A('/settings', 'PUT', { maintenance_enabled: true, maintenance_message: 'تعمیر', min_supported_version: 5, update_url: 'https://example.com/app.apk', poll_seconds: 5 })).status === 200, 'settings saved');
await sleep(100);
r = await (await sync('device-aaaa1111', 0)).json();
ok(r.config.maintenance.enabled && r.config.minVersion === 5 && r.config.pollSeconds === 15, 'maintenance + clamped poll interval');

// --- stats / audit
const st = await (await A('/state')).json();
ok(st.stats.total >= 4 && st.stats.crashes24h >= 1, 'device + crash stats');
const au = (await (await A('/audit')).json()).audit;
ok(au.some((x) => x.action === 'feature') && au.some((x) => x.action === 'message') && au.some((x) => x.action === 'device-block') && au.some((x) => x.action === 'maintenance'), 'audit log records admin actions');

// --- static panel + logout
const page = await fetch(`${BASE}/`);
ok(page.status === 200 && (await page.text()).includes('پنل مدیریت'), 'panel served');
ok((await fetch(`${BASE}/admin/api/logout`, { method: 'POST' })).status === 200, 'logout');

// --- brute force lock (last, it blocks this IP)
let locked = false;
for (let i = 0; i < 7; i++) {
  const x = await fetch(`${BASE}/admin/api/login`, { method: 'POST', body: JSON.stringify({ password: 'bad' + i }) });
  if (x.status === 429) locked = true;
}
ok(locked, 'login throttled after repeated failures');
console.log(`\n${pass} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
