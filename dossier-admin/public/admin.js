import { installArticleEditor } from './article-editor.js';

(() => {
  'use strict';
  const $ = (id) => document.getElementById(id);
  const fa = new Intl.NumberFormat('fa-IR');
  const dateFmt = new Intl.DateTimeFormat('fa-IR', { dateStyle: 'short', timeStyle: 'short' });
  const LEVELS = { info: 'عادی', warning: 'هشدار', critical: 'فوری' };

  let state = null;

  /* ---------------------------------------------------------------- http */
  async function api(path, method = 'GET', body) {
    const res = await fetch('/admin/api' + path, {
      method,
      credentials: 'same-origin',
      headers: { 'content-type': 'application/json', 'x-requested-with': 'dossier-admin' },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    const data = await res.json().catch(() => ({}));
    if (res.status === 401 && path !== '/login') {
      showLogin();
      throw new Error('نشست منقضی شد؛ دوباره وارد شوید.');
    }
    if (!res.ok) throw new Error(data.error || 'خطا در ارتباط با سرور');
    return data;
  }

  let toastTimer;
  function toast(text) {
    const el = $('toast');
    el.textContent = text;
    el.hidden = false;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => (el.hidden = true), 2600);
  }
  async function guard(fn) {
    try {
      return await fn();
    } catch (e) {
      toast(e.message);
    }
  }

  const el = (tag, props = {}, ...kids) => {
    const n = document.createElement(tag);
    for (const [k, v] of Object.entries(props)) {
      if (k === 'class') n.className = v;
      else if (k.startsWith('on')) n.addEventListener(k.slice(2), v);
      else n.setAttribute(k, v);
    }
    for (const kid of kids.flat()) n.append(kid instanceof Node ? kid : document.createTextNode(kid ?? ''));
    return n;
  };
  const when = (ts) => (ts ? dateFmt.format(new Date(ts * 1000)) : '—');

  // The article editor lives inside the «پیام جدید» form. It owns its own little
  // document model and hands back the JSON the Worker validates; nothing else in
  // the panel needs to know what a block is.
  const articleEditor = installArticleEditor({ post: api, guard, el, toast, $, document });

  /* ---------------------------------------------------------------- views */
  function showLogin() {
    $('app').hidden = true;
    $('login').hidden = false;
    $('password').value = '';
    $('password').focus();
  }
  function showApp() {
    $('login').hidden = true;
    $('app').hidden = false;
  }

  function render() {
    const { stats, settings, features } = state;
    $('stOnline').textContent = fa.format(stats.online);
    $('stActive').textContent = fa.format(stats.active24h);
    $('stTotal').textContent = fa.format(stats.total);
    $('stCrash').textContent = fa.format(stats.crashes24h);
    const fresh = stats.feedbackNew || 0;
    $('stFeedback').textContent = fa.format(fresh);
    const badge = $('fbBadge');
    badge.hidden = fresh === 0;
    badge.textContent = fresh > 0 ? String(fresh) : '';

    $('maintToggle').checked = settings.maintenance_enabled;
    $('maintMsg').value = settings.maintenance_message;
    const banner = $('banner');
    banner.hidden = !settings.maintenance_enabled;
    banner.textContent = 'حالت تعمیر روشن است؛ اپ برای همهٔ کاربران قفل شده.';

    const versions = $('versions');
    versions.replaceChildren(
      ...(stats.versions.length
        ? stats.versions.map((v) => el('span', { class: 'chip' }, `${v.version_name || '?'} (${v.version_code}) · ${v.n}`))
        : [el('span', { class: 'muted' }, 'هنوز دستگاهی ثبت نشده.')]),
    );

    $('sPoll').value = settings.poll_seconds;
    $('sMin').value = settings.min_supported_version;
    $('sUpdate').value = settings.update_url;

    renderFeatures(features);
  }

  function renderFeatures(features) {
    $('featureList').replaceChildren(
      ...features.map((f) => {
        const toggle = el('input', { type: 'checkbox', 'aria-label': f.title });
        toggle.checked = f.enabled;
        const msg = el('input', { maxlength: '300', placeholder: 'پیامی که هنگام خاموش بودن به کاربر نشان داده می‌شود (اختیاری)' });
        msg.value = f.disabled_message || '';
        const save = (enabled) =>
          guard(async () => {
            await api('/features/' + f.key, 'PUT', { enabled, disabled_message: msg.value });
            f.enabled = enabled;
            f.disabled_message = msg.value;
            toast(enabled ? `«${f.title}» روشن شد` : `«${f.title}» خاموش شد`);
            renderFeatures(state.features);
          }).catch(() => {});
        toggle.addEventListener('change', () => save(toggle.checked));
        msg.addEventListener('change', () => save(f.enabled));
        return el(
          'div',
          { class: 'card feature' + (f.enabled ? '' : ' off') },
          el(
            'div',
            { class: 'head' },
            el('div', {}, el('h2', {}, f.title, ' ', el('span', { class: 'state ' + (f.enabled ? 'on' : 'offc') }, f.enabled ? 'روشن' : 'خاموش')), el('p', { class: 'muted small' }, f.description, ' ', el('code', {}, f.key))),
            el('label', { class: 'switch' }, toggle, el('i')),
          ),
          msg,
        );
      }),
    );
  }

  async function loadState() {
    state = await api('/state');
    render();
  }

  async function loadMessages() {
    const { messages } = await api('/messages');
    const box = $('messageList');
    if (!messages.length) return box.replaceChildren(el('p', { class: 'muted' }, 'هنوز پیامی ارسال نشده.'));
    const t = Math.floor(Date.now() / 1000);
    box.replaceChildren(
      ...messages.map((m) => {
        const expired = m.expires_at && m.expires_at < t;
        const status = m.deleted ? 'حذف‌شده' : expired ? 'منقضی' : 'فعال';
        const del = el('button', { class: 'btn danger small', onclick: () => guard(async () => { await api('/messages/' + m.id, 'DELETE'); toast('پیام حذف شد'); loadMessages(); }) }, 'حذف');
        return el(
          'div',
          { class: 'msg' + (m.deleted || expired ? ' gone' : '') },
          el('strong', {}, m.title),
          el('div', {}, m.body),
          el(
            'div',
            { class: 'meta' },
            el('span', {}, when(m.created_at)),
            el('span', {}, LEVELS[m.level] || m.level),
            el('span', {}, m.audience === 'all' ? 'همه' : 'دستگاه‌های مشخص'),
            m.has_article ? el('span', { class: 'tag' }, 'مقاله') : '',
            el('span', {}, `تحویل ${fa.format(m.delivered || 0)} · باز ${fa.format(m.opened || 0)}${m.clicked ? ` · کلیک ${fa.format(m.clicked)}` : ''}`),
            el('span', {}, status),
            m.deleted ? '' : del,
          ),
        );
      }),
    );
  }

  async function loadDevices() {
    const { devices } = await api('/devices');
    const table = $('deviceTable');
    const head = el('tr', {}, ...['شناسه (برای کپی کلیک کنید)', 'نسخه', 'اندروید', 'زبان', 'اولین بار', 'آخرین ارتباط'].map((h) => el('th', {}, h)));
    const rows = devices.map((d) => {
      const id = el('td', { class: 'id', title: 'کپی' }, d.id);
      id.addEventListener('click', () => navigator.clipboard?.writeText(d.id).then(() => toast('شناسه کپی شد')));
      return el('tr', {}, id, el('td', {}, `${d.version_name || '?'} (${d.version_code})`), el('td', {}, 'API ' + d.sdk), el('td', {}, d.locale), el('td', {}, when(d.first_seen)), el('td', {}, when(d.last_seen)));
    });
    table.replaceChildren(head, ...rows);
  }

  /* -------------------------------------------------------------- feedback */
  let fbKind = '';
  const FB_KIND = { bug: 'باگ', feature: 'قابلیت' };
  const FB_STATUS = { new: 'جدید', read: 'خوانده شد', resolved: 'حله شد' };
  const shortId = (id) => String(id || '').slice(0, 8);

  async function loadFeedback() {
    const { feedback } = await api('/feedback' + (fbKind ? `?kind=${fbKind}` : ''));
    const box = $('feedbackList');
    if (!feedback.length) {
      box.replaceChildren(el('p', { class: 'muted' }, 'هنوز بازخوردی نرسیده است.'));
      return;
    }
    box.replaceChildren(
      ...feedback.map((f) => {
        const kindPill = el('span', { class: 'pill pill--' + f.kind }, f.kind === 'bug' ? '🐞 باگ' : '✨ قابلیت جدید');
        const statusPill = el('span', { class: 'pill pill--status fb-status--' + f.status }, FB_STATUS[f.status] || f.status);
        const whenLine = el('div', { class: 'meta' },
          el('span', {}, when(f.created_at)),
          el('span', {}, f.platform === 'web' ? 'وب' : 'اپ اندروید'),
          el('span', {}, `${f.version_name || '?'} (${f.version_code || 0})`),
          el('span', { class: 'id', title: 'کپی شناسه دستگاه' }, shortId(f.device_id)),
          el('span', {}, `kyb ${fa.format(f.sdk || 0)}`),
        );
        whenLine.querySelector('.id').addEventListener('click', () => navigator.clipboard?.writeText(f.device_id).then(() => toast('شناسه کپی شد')));
        const image = f.image_token
          ? el('a', { class: 'fb-image', href: '/api/img/' + f.image_token, target: '_blank', rel: 'noopener' },
              el('img', { src: '/api/img/' + f.image_token, alt: 'پیوست کاربر', loading: 'lazy' }))
          : null;
        const toggleRead = el('button', {
          class: 'btn ghost small',
          onclick: () => setFeedbackStatus(f.id, f.status === 'new' ? 'read' : 'new'),
        }, f.status === 'new' ? 'خوانده شد' : 'علامتی «جدید»');
        const toggleResolve = el('button', {
          class: 'btn small' + (f.status === 'resolved' ? '' : ' primary'),
          onclick: () => setFeedbackStatus(f.id, f.status === 'resolved' ? 'read' : 'resolved'),
        }, f.status === 'resolved' ? 'بازگشایی' : 'حله شد');
        const del = el('button', {
          class: 'btn danger small',
          onclick: () => guard(async () => { await api('/feedback/' + f.id, 'DELETE'); toast('بازخورد حذف شد'); loadFeedback(); }),
        }, 'حذف');
        return el('article', { class: 'fb fb--' + f.status },
          el('div', { class: 'fb__top' }, kindPill, statusPill, el('span', { class: 'grow' })),
          el('p', { class: 'fb__msg', dir: 'auto' }, f.message),
          image,
          f.note ? el('p', { class: 'fb__note', dir: 'auto' }, 'یادداشت: ', f.note) : null,
          whenLine,
          el('div', { class: 'row fb__actions' }, toggleRead, toggleResolve, el('span', { class: 'grow' }), del));
      }),
    );
  }

  async function setFeedbackStatus(id, status) {
    await guard(async () => {
      await api('/feedback/' + id, 'PUT', { status });
      toast(FB_STATUS[status] ? `بازخورد: ${FB_STATUS[status]}` : 'ذخیره شد');
      const badge = $('fbBadge');
      const current = Number(badge.hidden ? 0 : badge.textContent) || 0;
      if (status === 'new') badge.textContent = String(current + 1);
      else if (current > 1) badge.textContent = String(current - 1);
      else badge.hidden = true;
      loadFeedback();
      loadState().catch(() => {});
    });
  }

  /* ---------------------------------------------------------------- events */
  $('fbFilters').addEventListener('click', (e) => {
    const b = e.target.closest('button[data-kind]');
    if (!b) return;
    fbKind = b.dataset.kind;
    for (const x of $('fbFilters').children) x.classList.toggle('on', x === b);
    guard(loadFeedback);
  });
  $('stFeedbackTile').addEventListener('click', () => $('tabs').querySelector('[data-tab="feedback"]')?.click());

  $('tabs').addEventListener('click', (e) => {
    const b = e.target.closest('button[data-tab]');
    if (!b) return;
    for (const x of $('tabs').children) x.classList.toggle('on', x === b);
    for (const s of document.querySelectorAll('main.wrap > section')) s.hidden = s.id !== 'tab-' + b.dataset.tab;
    guard(async () => {
      if (b.dataset.tab === 'notify') await loadMessages();
      else if (b.dataset.tab === 'devices') await loadDevices();
      else if (b.dataset.tab === 'feedback') await loadFeedback();
      else await loadState();
    });
  });

  $('loginForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    $('loginError').textContent = '';
    try {
      await api('/login', 'POST', { password: $('password').value });
      showApp();
      await loadState();
    } catch (err) {
      $('loginError').textContent = err.message;
    }
  });
  $('logout').addEventListener('click', async () => {
    await api('/logout', 'POST').catch(() => {});
    showLogin();
  });

  function saveMaintenance() {
    const s = state.settings;
    return guard(async () => {
      await api('/settings', 'PUT', {
        ...s,
        maintenance_enabled: $('maintToggle').checked,
        maintenance_message: $('maintMsg').value,
      });
      await loadState();
      toast($('maintToggle').checked ? 'حالت تعمیر روشن شد' : 'ذخیره شد');
    });
  }
  $('maintToggle').addEventListener('change', () => {
    if ($('maintToggle').checked && !confirm('اپ برای همهٔ کاربران قفل می‌شود. ادامه می‌دهید؟')) {
      $('maintToggle').checked = false;
      return;
    }
    saveMaintenance();
  });
  $('maintSave').addEventListener('click', saveMaintenance);

  $('settingsForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    $('settingsError').textContent = '';
    try {
      await api('/settings', 'PUT', {
        ...state.settings,
        poll_seconds: Number($('sPoll').value),
        min_supported_version: Number($('sMin').value),
        update_url: $('sUpdate').value,
      });
      await loadState();
      toast('ذخیره شد');
    } catch (err) {
      $('settingsError').textContent = err.message;
    }
  });

  $('nAudience').addEventListener('change', () => ($('nTargetsWrap').hidden = $('nAudience').value !== 'devices'));
  $('notifyForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    $('notifyError').textContent = '';
    const toAll = $('nAudience').value === 'all';
    if (toAll && !confirm('این پیام برای همهٔ کاربران ارسال می‌شود. ادامه می‌دهید؟')) return;
    try {
      // Built before the request so a half-filled block names itself here, in the
      // panel, rather than as an opaque 400 from the Worker.
      const article = articleEditor?.value();
      await api('/messages', 'POST', {
        title: $('nTitle').value,
        body: $('nBody').value,
        level: $('nLevel').value,
        url: $('nUrl').value,
        expires_in_hours: Number($('nExpire').value),
        min_version: Number($('nMin').value),
        max_version: Number($('nMax').value),
        audience: $('nAudience').value,
        target_devices: $('nTargets').value.split(/\s+/).filter(Boolean),
        article,
      });
      $('notifyForm').reset();
      articleEditor?.reset();
      $('nTargetsWrap').hidden = true;
      toast('پیام ارسال شد؛ دستگاه‌ها در چند ثانیه تا یک دقیقه دریافت می‌کنند.');
      await loadMessages();
    } catch (err) {
      $('notifyError').textContent = err.message;
    }
  });

  /* ---------------------------------------------------------------- boot */
  (async () => {
    try {
      await loadState();
      showApp();
    } catch {
      showLogin();
    }
  })();
})();
