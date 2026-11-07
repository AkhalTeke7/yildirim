/**
 * The article editor for the «پیام جدید» form.
 *
 * The article is what the phone's sheet draws, and the panel is the only thing
 * that writes it — so this has to be usable by whoever writes the announcements,
 * not just by whoever wrote the app. Blocks are a reorderable list, each with the
 * two or three fields its type actually has; the JSON the Worker stores is built
 * in `value()` and is never shown, except in the read-only preview.
 *
 * Images go through the panel's existing `/admin/api/images` upload, so a message
 * can only ever reference a picture on this Worker. The Worker validates again on
 * save; this file validates only enough to fail fast and say which field is wrong.
 */

const BLOCK_MENU = [
  ['paragraph', 'پاراگراف'],
  ['heading', 'تیتر'],
  ['list', 'فهرست'],
  ['image', 'عکس'],
  ['gallery', 'گالری'],
  ['callout', 'کادر هشدار'],
  ['quote', 'نقل قول'],
  ['stats', 'آمار'],
  ['linkcard', 'کارت لینک'],
  ['button', 'دکمه'],
  ['divider', 'خط جداکننده'],
  ['spacer', 'فاصله'],
  ['code', 'کد'],
];

const TONE_MENU = [['info', 'اطلاع'], ['success', 'موفق'], ['warning', 'هشدار'], ['critical', 'بحرانی']];

let session = { post: null, guard: null, el: null, toast: null, $: null, document: null };

/**
 * @param {{post: Function, guard: Function, el: Function, toast: Function, $: Function, document: Document}} deps
 */
export function installArticleEditor(deps) {
  session = deps;
  const { el, $ } = session;
  const root = $('articleEditor');
  if (!root) return;

  /** @type {Array<object>} the working copy, in display order */
  let blocks = [];
  let options = { theme: 'auto', ctaSticky: true, showShare: true, showReadTime: true, accent: '' };
  let meta = { category: '', readMinutes: 0, lead: '', lang: '', dir: '' };
  let cta = [];

  const list = el('div', { class: 'ae-list' });
  const optionsBoxHolder = el('div', {});
  const metaBox = el('div', { class: 'ae-meta' });
  const ctaBox = el('div', { class: 'ae-cta' });

  root.append(
    el('details', { class: 'ae' },
      el('summary', { class: 'ae__summary' }, 'مقالهٔ کامل (اختیاری)',
        el('span', { class: 'muted small' }, '— اگر خالی بماند، همان عنوان و متن بالا در شیت نشان داده می‌شود.')),
      el('div', { class: 'ae__body' },
        metaBox,
        list,
        addBar(),
        el('h3', { class: 'ae__h' }, 'دکمه‌های پایین شیت'),
        ctaBox,
        el('button', { type: 'button', class: 'btn ghost small', onclick: () => { cta.push({ label: '', action: { type: 'url', url: '' }, style: 'primary' }); paintCta(); } }, '+ دکمه'),
        optionsBoxHolder)),
  );

  function addBar() {
    const select = el('select', { class: 'ae-add' },
      BLOCK_MENU.map(([value, label]) => el('option', { value }, label)));
    return el('div', { class: 'ae-addbar' },
      select,
      el('button', {
        type: 'button', class: 'btn small',
        onclick: () => {
          blocks.push(blank(select.value));
          paintBlocks();
        },
      }, '+ افزودن بلوک'));
  }

  /** The empty shape of a block, matching what the Worker validates. */
  function blank(type) {
    switch (type) {
      case 'heading': return { type, level: 2, text: '' };
      case 'paragraph': return { type, text: '' };
      case 'list': return { type, style: 'bullet', items: [''] };
      case 'image': return { type, url: '', caption: '', aspect: '', fit: 'cover', link: '' };
      case 'gallery': return { type, images: [{ url: '', caption: '' }] };
      case 'callout': return { type, tone: 'info', title: '', text: '' };
      case 'quote': return { type, text: '', by: '' };
      case 'stats': return { type, items: [{ value: '', label: '', tone: 'info' }] };
      case 'linkcard': return { type, title: '', subtitle: '', url: '', iconUrl: '' };
      case 'button': return { type, label: '', action: { type: 'url', url: '' }, style: 'primary' };
      case 'divider': return { type };
      case 'spacer': return { type, size: 'm' };
      case 'code': return { type, text: '' };
      default: return { type: 'paragraph', text: '' };
    }
  }

  /* ------------------------------------------------------------ painting */

  function paintBlocks() {
    const { el } = session;
    if (!blocks.length) {
      list.replaceChildren(el('p', { class: 'muted small' }, 'هنوز بلوکی نیست. متن پیام بالا در شیت نمایش داده می‌شود.'));
      return;
    }
    list.replaceChildren(...blocks.map((block, index) => row(block, index)));
  }

  function row(block, index) {
    const { el } = session;
    const move = (delta) => {
      const to = index + delta;
      if (to < 0 || to >= blocks.length) return;
      [blocks[index], blocks[to]] = [blocks[to], blocks[index]];
      paintBlocks();
    };
    const label = BLOCK_MENU.find(([value]) => value === block.type)?.[1] || block.type;
    return el('div', { class: 'ae-row' },
      el('div', { class: 'ae-row__head' },
        el('strong', {}, label),
        el('span', { class: 'grow' }),
        el('button', { type: 'button', class: 'btn ghost small', title: 'بالا', onclick: () => move(-1) }, '↑'),
        el('button', { type: 'button', class: 'btn ghost small', title: 'پایین', onclick: () => move(1) }, '↓'),
        el('button', {
          type: 'button', class: 'btn danger small', title: 'حذف',
          onclick: () => { blocks.splice(index, 1); paintBlocks(); },
        }, '✕')),
      fields(block));
  }

  function field(label, input) {
    const { el } = session;
    return el('label', { class: 'ae-field' }, el('span', {}, label), input);
  }

  function input(block, key, { multiline = false, dir = '', placeholder = '' } = {}) {
    const { el } = session;
    const props = {
      value: block[key] ?? '',
      placeholder,
      oninput: (e) => { block[key] = e.target.value; },
    };
    if (dir) props.dir = dir;
    if (multiline) {
      const area = el('textarea', { ...props, rows: 3 });
      area.value = block[key] ?? '';
      return area;
    }
    const node = el('input', { ...props, type: 'text' });
    node.value = block[key] ?? '';
    return node;
  }

  function select(block, key, menu) {
    const node = session.el('select', { onchange: (e) => { block[key] = e.target.value; } },
      menu.map(([value, label]) => session.el('option', { value }, label)));
    node.value = block[key];
    return node;
  }

  /** An image slot: the token/path the Worker stores, with a preview and an upload button. */
  function imageField(block, key, label) {
    const { el } = session;
    const preview = el('img', { class: 'ae-thumb', alt: '' });
    const set = (url) => {
      block[key] = url;
      preview.src = url || '';
      preview.hidden = !url;
    };
    const file = el('input', {
      type: 'file', accept: 'image/jpeg,image/png,image/webp', class: 'ae-file',
      onchange: async (e) => {
        const chosen = e.target.files?.[0];
        if (!chosen) return;
        await session.guard(async () => {
          const url = await uploadImage(chosen);
          set(url);
          session.toast('عکس آپلود شد.');
        });
        e.target.value = '';
      },
    });
    set(block[key]);
    return el('div', { class: 'ae-field' },
      el('span', {}, label),
      el('div', { class: 'ae-imgrow' }, preview, file,
        el('button', {
          type: 'button', class: 'btn ghost small',
          onclick: () => {
            const typed = prompt('آدرس عکس (/api/img/...):', block[key] || '/api/img/');
            if (typed !== null) set(typed.trim());
          },
        }, 'آدرس')),
    );
  }

  function fields(block) {
    const { el } = session;
    switch (block.type) {
      case 'heading':
        return el('div', { class: 'ae-fields' },
          field('تیتر', input(block, 'text')),
          field('سطح', select(block, 'level', [[2, 'H2'], [3, 'H3']])));
      case 'paragraph':
        return el('div', { class: 'ae-fields' }, field('متن', input(block, 'text', { multiline: true })));
      case 'list':
        return el('div', { class: 'ae-fields' },
          field('شکل', select(block, 'style', [['bullet', 'نقطه‌ای'], ['number', 'شماره‌دار']])),
          itemsEditor(block));
      case 'image':
        return el('div', { class: 'ae-fields' },
          imageField(block, 'url', 'عکس'),
          field('زیرنویس', input(block, 'caption')),
          field('نسبت (مثلاً 16:9)', input(block, 'aspect', { dir: 'ltr', placeholder: '16:9' })),
          field('نمایش', select(block, 'fit', [['cover', 'پرکردن'], ['contain', 'کامل']])),
          field('لینک کلیک (https)', input(block, 'link', { dir: 'ltr', placeholder: 'https://' })));
      case 'gallery':
        return el('div', { class: 'ae-fields' },
          ...block.images.map((image, i) => el('div', { class: 'ae-sub' },
            imageField(image, 'url', `عکس ${i + 1}`),
            field('زیرنویس', input(image, 'caption')))),
          el('button', { type: 'button', class: 'btn ghost small', onclick: () => { block.images.push({ url: '', caption: '' }); paintBlocks(); } }, '+ عکس'));
      case 'callout':
        return el('div', { class: 'ae-fields' },
          field('رنگ', select(block, 'tone', TONE_MENU)),
          field('تیتر', input(block, 'title')),
          field('متن', input(block, 'text', { multiline: true })));
      case 'quote':
        return el('div', { class: 'ae-fields' },
          field('متن', input(block, 'text', { multiline: true })),
          field('گوینده', input(block, 'by')));
      case 'stats':
        return el('div', { class: 'ae-fields' },
          ...block.items.map((stat) => el('div', { class: 'ae-sub' },
            field('مقدار', input(stat, 'value')),
            field('برچسب', input(stat, 'label')),
            field('رنگ', select(stat, 'tone', [...TONE_MENU, ['up', 'سود'], ['down', 'ضرر']])))),
          el('button', { type: 'button', class: 'btn ghost small', onclick: () => { block.items.push({ value: '', label: '', tone: 'info' }); paintBlocks(); } }, '+ آمار'));
      case 'linkcard':
        return el('div', { class: 'ae-fields' },
          field('تیتر', input(block, 'title')),
          field('زیرتیتر', input(block, 'subtitle')),
          field('لینک (https)', input(block, 'url', { dir: 'ltr', placeholder: 'https://' })),
          imageField(block, 'iconUrl', 'آیکن'));
      case 'button':
        return el('div', { class: 'ae-fields' },
          field('برچسب', input(block, 'label')),
          field('ظاهر', select(block, 'style', [['primary', 'اصلی'], ['secondary', 'دوم'], ['ghost', 'خطی']])),
          actionEditor(block));
      case 'spacer':
        return el('div', { class: 'ae-fields' }, field('اندازه', select(block, 'size', [['s', 'کوچک'], ['m', 'متوسط'], ['l', 'بزرگ']])));
      case 'code':
        return el('div', { class: 'ae-fields' }, field('کد', input(block, 'text', { multiline: true, dir: 'ltr' })));
      default:
        return el('div', {});
    }
  }

  /** A list block's strings. Reordering is at the block level; items are append/remove. */
  function itemsEditor(block) {
    const { el } = session;
    const rows = block.items.map((text, i) => {
      const node = el('input', {
        type: 'text',
        oninput: (e) => { block.items[i] = e.target.value; },
      });
      node.value = text;
      return el('div', { class: 'ae-sub ae-inline' },
        node,
        el('button', {
          type: 'button', class: 'btn danger small', title: 'حذف آیتم',
          onclick: () => { block.items.splice(i, 1); paintBlocks(); },
        }, '✕'));
    });
    return el('div', { class: 'ae-fields' },
      el('span', {}, 'آیتم‌ها'),
      ...rows,
      el('button', { type: 'button', class: 'btn ghost small', onclick: () => { block.items.push(''); paintBlocks(); } }, '+ آیتم'));
  }

  /** A button's action: a link, a screen in the app, or the update prompt. */
  function actionEditor(block) {
    const { el } = session;
    const wrap = el('div', { class: 'ae-fields' });
    const paint = () => {
      const type = block.action.type;
      const value = type === 'route' ? block.action.route : type === 'url' ? block.action.url : '';
      const node = el('input', {
        type: 'text', dir: 'ltr',
        placeholder: type === 'route' ? 'journal' : 'https://',
        oninput: (e) => {
          if (type === 'route') block.action.route = e.target.value.trim();
          else if (type === 'url') block.action.url = e.target.value.trim();
        },
      });
      node.value = value || '';
      wrap.replaceChildren(
        field('نوع', (() => {
          const s = el('select', {
            onchange: (e) => {
              const next = e.target.value;
              block.action = next === 'url' ? { type: 'url', url: '' }
                : next === 'route' ? { type: 'route', route: 'journal' }
                  : { type: next };
              paint();
            },
          },
          el('option', { value: 'url' }, 'بازکردن لینک'),
          el('option', { value: 'route' }, 'رفتن به صفحهٔ اپ'),
          el('option', { value: 'update' }, 'به‌روزرسانی اپ'),
          el('option', { value: 'dismiss' }, 'بستن شیت'));
          s.value = type;
          return s;
        })()),
        type === 'url' || type === 'route' ? field(type === 'route' ? 'صفحه (markets | journal | alerts | …)' : 'لینک (https)', node) : null,
      );
    };
    paint();
    return wrap;
  }

  function paintCta() {
    const { el } = session;
    if (!cta.length) {
      ctaBox.replaceChildren(el('p', { class: 'muted small' }, 'بدون دکمه — شیت فقط خواندنی است.'));
      return;
    }
    ctaBox.replaceChildren(...cta.map((button, index) => el('div', { class: 'ae-sub' },
      el('div', { class: 'ae-row__head' },
        el('strong', {}, `دکمه ${index + 1}`),
        el('span', { class: 'grow' }),
        el('button', { type: 'button', class: 'btn danger small', onclick: () => { cta.splice(index, 1); paintCta(); } }, '✕')),
      field('برچسب', (() => {
        const n = el('input', { type: 'text', oninput: (e) => { button.label = e.target.value; } });
        n.value = button.label;
        return n;
      })()),
      field('ظاهر', (() => {
        const s = el('select', { onchange: (e) => { button.style = e.target.value; } },
          el('option', { value: 'primary' }, 'اصلی'),
          el('option', { value: 'secondary' }, 'دوم'),
          el('option', { value: 'ghost' }, 'خطی'));
        s.value = button.style;
        return s;
      })()),
      actionEditor(button))));
  }

  function optionsBox() {
    const { el } = session;
    const theme = el('select', { onchange: (e) => { options.theme = e.target.value; } },
      el('option', { value: 'auto' }, 'مثل خود اپ'),
      el('option', { value: 'dark' }, 'همیشه تیره'),
      el('option', { value: 'light' }, 'همیشه روشن'));
    theme.value = options.theme;
    return el('div', { class: 'ae-fields ae-options' },
      el('h3', { class: 'ae__h' }, 'ظاهر'),
      field('تم شیت', theme),
      field('رنگ تأکید (#rrggbb، اختیاری)', (() => {
        const n = el('input', {
          type: 'text', dir: 'ltr', placeholder: '#d13b2f',
          oninput: (e) => { options.accent = e.target.value.trim(); },
        });
        n.value = options.accent;
        return n;
      })()),
      el('p', { class: 'muted small' }, 'رنگ تأکید فقط وقتی اعمال می‌شود که کنتراست کافی با پنل داشته باشد؛ وگرنه رنگ تم استفاده می‌شود.'),
      check('دکمه‌ها پایین شیت ثابت بمانند', options.ctaSticky, (v) => { options.ctaSticky = v; }),
      check('دکمهٔ اشتراک‌گذاری', options.showShare, (v) => { options.showShare = v; }),
      check('نمایش زمان مطالعه', options.showReadTime, (v) => { options.showReadTime = v; }));
  }

  function check(label, initial, onChange) {
    const { el } = session;
    const box = el('input', { type: 'checkbox', onchange: (e) => onChange(e.target.checked) });
    box.checked = initial;
    return el('label', { class: 'check' }, box, label);
  }

  function paintMeta() {
    const { el } = session;
    const mk = (key, props, cast = (v) => v) => {
      const n = el('input', {
        type: 'text', ...props,
        oninput: (e) => { meta[key] = cast(e.target.value); },
      });
      n.value = meta[key] ?? '';
      return n;
    };
    metaBox.replaceChildren(
      el('div', { class: 'ae-grid' },
        field('دسته (اختیاری)', mk('category', { placeholder: 'به‌روزرسانی' })),
        field('زمان مطالعه (دقیقه)', mk('readMinutes', { dir: 'ltr' }, (v) => Number(v) || 0)),
        field('زبان (fa, en)', mk('lang', { dir: 'ltr', placeholder: 'fa' })),
        field('جهت', (() => {
          const s = el('select', { onchange: (e) => { meta.dir = e.target.value; } },
            el('option', { value: '' }, 'خودکار'),
            el('option', { value: 'rtl' }, 'راست‌به‌چپ'),
            el('option', { value: 'ltr' }, 'چپ‌به‌راست'));
          s.value = meta.dir;
          return s;
        })())),
      field('لید (خلاصهٔ کوتاه زیر عنوان)', (() => {
        const n = el('textarea', { rows: 2, oninput: (e) => { meta.lead = e.target.value; } });
        n.value = meta.lead;
        return n;
      })()));
  }

  /** Upload through the panel's own image endpoint and return `/api/img/<token>`. */
  async function uploadImage(file) {
    const compressed = await shrink(file);
    const res = await fetch('/admin/api/images', {
      method: 'POST',
      credentials: 'same-origin',
      headers: { 'content-type': compressed.type, 'x-requested-with': 'dossier-admin' },
      body: compressed,
    });
    if (res.status === 401) throw new Error('نشست منقضی شد؛ دوباره وارد شوید.');
    const data = await res.json().catch(() => ({}));
    if (!res.ok || !data.url) throw new Error(data.error || 'آپلود عکس ناموفق بود.');
    return data.url;
  }

  /** Same rule the panel uses everywhere: at most 1200px on the long edge. */
  async function shrink(file) {
    const bitmap = await createImageBitmap(file);
    const scale = Math.min(1, 1200 / Math.max(bitmap.width, bitmap.height));
    if (scale === 1 && file.size < 500_000) return file;
    const canvas = session.document.createElement('canvas');
    canvas.width = Math.round(bitmap.width * scale);
    canvas.height = Math.round(bitmap.height * scale);
    canvas.getContext('2d').drawImage(bitmap, 0, 0, canvas.width, canvas.height);
    const blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/jpeg', 0.82));
    return blob || file;
  }

  /* ------------------------------------------------------------ value in/out */

  /**
   * The article to send, or null when the editor is untouched.
   *
   * Anything the Worker would reject is caught here first, with the field named,
   * because a 400 from the Worker arrives without that context.
   */
  function value() {
    // Two different things, deliberately: a block the admin never touched is
    // dropped quietly (they added a row to see what it looks like), but a block
    // they started filling in is an error — silently discarding half-written text
    // is how a message goes out missing the screenshot it was written around.
    const used = blocks.filter((block) => !isBlank(block));
    for (const [index, block] of used.entries()) {
      incomplete(block, index);
    }
    if (!used.length && !meta.lead.trim() && cta.length === 0) return null;

    for (const [index, button] of cta.entries()) {
      if (!button.label.trim()) throw new Error(`دکمهٔ ${index + 1}: برچسب لازم است.`);
      requireAction(button.action, `دکمهٔ ${index + 1}`);
    }

    return {
      v: 1,
      lang: meta.lang.trim(),
      dir: meta.dir,
      category: meta.category.trim() ? { label: meta.category.trim() } : null,
      readMinutes: Number(meta.readMinutes) || 0,
      author: null,
      hero: null,
      lead: meta.lead.trim(),
      blocks: used,
      cta,
      options: { ...options, accent: options.accent || '' },
    };
  }

  function requireAction(action, where) {
    if (!action) throw new Error(`${where}: عملکرد دکمه تعریف نشده.`);
    if (action.type === 'url' && !/^https:\/\//i.test(action.url || '')) throw new Error(`${where}: لینک باید https باشد.`);
    if (action.type === 'route' && !(action.route || '').trim()) throw new Error(`${where}: صفحه انتخاب نشده.`);
  }

  /** Nothing at all entered: safe to drop. */
  function isBlank(block) {
    switch (block.type) {
      case 'divider': case 'spacer': return false;
      case 'paragraph': case 'heading': case 'quote': case 'code': return !block.text.trim();
      case 'image': return !block.url && !block.caption.trim() && !block.link.trim();
      case 'gallery': return !block.images.some((image) => image.url || image.caption.trim());
      case 'list': return !block.items.some((text) => String(text).trim());
      case 'callout': return !block.text.trim() && !block.title.trim();
      case 'stats': return !block.items.some((stat) => stat.value.trim() || stat.label.trim());
      case 'linkcard': return !block.url.trim() && !block.title.trim();
      case 'button': return !block.label.trim();
      default: return true;
    }
  }

  /** Started, but not finished: named in the error so the field can be found. */
  function incomplete(block, index) {
    const label = BLOCK_MENU.find(([value]) => value === block.type)?.[1] || block.type;
    const where = `بلوک ${index + 1} (${label})`;
    switch (block.type) {
      case 'image':
        if (!block.url) throw new Error(`${where}: عکس انتخاب نشده.`);
        break;
      case 'gallery':
        if (block.images.some((image) => !image.url)) throw new Error(`${where}: یک عکس بدون فایل است.`);
        break;
      case 'linkcard':
        if (!block.title.trim()) throw new Error(`${where}: تیتر لازم است.`);
        if (!/^https:\/\//i.test(block.url)) throw new Error(`${where}: لینک باید https باشد.`);
        break;
      case 'button':
        requireAction(block.action, where);
        break;
      default:
        break;
    }
  }

  function reset() {
    blocks = [];
    cta = [];
    meta = { category: '', readMinutes: 0, lead: '', lang: '', dir: '' };
    options = { theme: 'auto', ctaSticky: true, showShare: true, showReadTime: true, accent: '' };
    paintBlocks();
    paintCta();
    paintMeta();
    // The option controls hold their own checked state, so they are rebuilt from
    // the defaults rather than left showing the previous article's choices.
    optionsBoxHolder.replaceChildren(optionsBox());
    root.querySelector('details')?.removeAttribute('open');
  }

  optionsBoxHolder.append(optionsBox());
  paintBlocks();
  paintCta();
  paintMeta();

  return { value, reset };
}
