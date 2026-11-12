/**
 * Feedback — Classic's bug/feature report with screenshot, in Bento tiles.
 * The phone re-encodes the image and adds device/app metadata; the payload is
 * exactly `{kind, message, imageDataUrl?}`.
 */
import { sendFeedback } from '../actions.js';
import { downscaleImage } from '../../image-downscale.js';
import { btn, chip, el, hint, input, label, mono, textarea, tile, titleRow } from '../kit.js';

const MAX_MESSAGE = 4000;

export default async function feedbackView(ctx) {
  let kind = 'bug';
  let image = null;
  let sending = false;
  const page = el('div', { class: 'b-stack' });
  const counter = mono(`0 / ${MAX_MESSAGE}`);
  const error = el('p', { class: 'b-hint', style: { color: 'var(--rose)' } });
  const message = textarea({ label: 'Your feedback', placeholder: 'What happened? What did you expect?', maxlength: MAX_MESSAGE });
  message.addEventListener('input', () => { counter.textContent = `${message.value.length} / ${MAX_MESSAGE}`; error.textContent = ''; });
  const preview = el('img', { alt: 'Screenshot', hidden: true, style: { width: '100%', borderRadius: '12px' } });
  const picker = el('input', { type: 'file', accept: 'image/*', hidden: true });
  const setImage = (dataUrl) => {
    image = dataUrl;
    if (dataUrl) { preview.src = dataUrl; preview.hidden = false; }
    else { preview.removeAttribute('src'); preview.hidden = true; picker.value = ''; }
  };
  picker.addEventListener('change', async () => {
    try { setImage(await downscaleImage(picker.files?.[0])); }
    catch (e) { error.textContent = e.message || 'That image could not be read.'; }
  });
  const onPaste = async (event) => {
    const file = Array.from(event.clipboardData?.items || [])
      .filter((item) => item.type?.startsWith('image/')).map((item) => item.getAsFile?.()).find(Boolean);
    if (!file) return;
    event.preventDefault();
    try { setImage(await downscaleImage(file)); } catch (e) { error.textContent = e.message; }
  };
  page.addEventListener('paste', onPaste);
  const kindRow = el('div', { class: 'b-row b-row--wrap' });
  function paintKind() {
    renderKind();
  }
  function renderKind() {
    kindRow.replaceChildren(
      chip('Bug report', { active: kind === 'bug', onClick: () => { kind = 'bug'; renderKind(); } }),
      chip('Feature request', { active: kind === 'feature', onClick: () => { kind = 'feature'; renderKind(); } }));
  }
  renderKind();
  const submit = btn('Send to the team', { icon: 'send', wide: true, onClick: async () => {
    if (sending) return;
    const text = message.value.trim();
    if (text.length < 3) { error.textContent = 'Write a little more so the team can act on it.'; return; }
    sending = true; submit.disabled = true; error.textContent = '';
    try {
      await sendFeedback({ kind, message: text, ...(image ? { imageDataUrl: image } : {}) });
      ctx.toast(kind === 'bug' ? 'Bug report sent — thank you!' : 'Feature request sent — thank you!', { tone: 'ok' });
      message.value = ''; counter.textContent = `0 / ${MAX_MESSAGE}`; setImage(null);
    } catch (e) {
      error.textContent = e.message || 'The report could not reach the team.';
    } finally { sending = false; submit.disabled = false; }
  } });
  page.append(
    titleRow('Feedback'),
    hint('Straight to the Yildirim team. Your device model, Android version and app version ride along.'),
    el('div', { class: 'b-feedback-compose b-stack' },
      tile({ tone: 'violet', wide: true, pad: 'lg', class: 'b-form-intro' }, label('01 · Choose a direction'), kindRow),
      tile({ wide: true, pad: 'lg', class: 'b-form-card' }, label('02 · Tell us more'), message,
        el('div', { class: 'b-row b-row--between' }, hint('What happened and what should change?'), counter))),
    tile({ wide: true, pad: 'lg', class: 'b-feedback-attachment b-form-card' }, label('03 · Add context'), titleRow('Screenshot'),
      hint('Browse or paste an image. The phone adds app and device details automatically.'), picker,
      el('div', { class: 'b-form-actions' }, btn('Browse', { sm: true, variant: 'ghost', onClick: () => picker.click() }),
        btn('Remove', { sm: true, variant: 'quiet', onClick: () => setImage(null) })), preview),
    error, submit);
  return { node: page, dispose: () => page.removeEventListener('paste', onPaste) };
}
