/** The phone's feedback composition, using the same report and image payload. */
import { sendFeedback } from '../actions.js';
import { downscaleImage } from '../../image-downscale.js';
import { btn, el, eyebrow, hint, icon, label, mono, textarea, tile, titleRow } from '../kit.js';

const MAX_MESSAGE = 4000;

export default async function feedbackView(ctx) {
  let kind = 'bug';
  let image = null;
  let sending = false;
  const page = el('div', { class: 'b-stack b-feedback-page' });
  const counter = mono(`0 / ${MAX_MESSAGE}`);
  const status = el('p', { class: 'b-hint b-feedback-status', role: 'status', 'aria-live': 'polite' });
  const message = textarea({ label: 'Your feedback', placeholder: 'What happened? What did you expect?', maxlength: MAX_MESSAGE });
  const preview = el('img', { class: 'b-feedback-preview', alt: 'Attached screenshot', hidden: true });
  const picker = el('input', { type: 'file', accept: 'image/*', hidden: true });
  const attachmentHint = hint('PNG or JPEG');
  const remove = btn('Remove screenshot', { sm: true, variant: 'ghost', onClick: () => setImage(null) });
  remove.hidden = true;
  const setImage = (dataUrl) => {
    image = dataUrl;
    if (dataUrl) { preview.src = dataUrl; preview.hidden = false; }
    else { preview.removeAttribute('src'); preview.hidden = true; picker.value = ''; }
    attachmentHint.textContent = dataUrl ? 'Screenshot attached' : 'PNG or JPEG';
    remove.hidden = !dataUrl;
  };
  async function useImage(file) {
    if (!file) return;
    try { setImage(await downscaleImage(file)); status.textContent = 'Screenshot attached'; }
    catch (error) { status.textContent = error.message || 'That image could not be read.'; }
  }
  picker.addEventListener('change', () => useImage(picker.files?.[0]));
  const onPaste = (event) => {
    const file = Array.from(event.clipboardData?.items || [])
      .filter((item) => item.type?.startsWith('image/')).map((item) => item.getAsFile?.()).find(Boolean);
    if (!file) return;
    event.preventDefault();
    useImage(file);
  };
  async function pasteImage() {
    if (!navigator.clipboard?.read) {
      status.textContent = 'Paste an image with your keyboard, or attach a file.';
      return;
    }
    try {
      const entries = await navigator.clipboard.read();
      for (const entry of entries) {
        const type = entry.types.find((candidate) => candidate.startsWith('image/'));
        if (type) { await useImage(await entry.getType(type)); return; }
      }
      status.textContent = 'No image on the clipboard.';
    } catch {
      status.textContent = 'Clipboard access was unavailable. Paste with your keyboard or attach a file.';
    }
  }
  page.addEventListener('paste', onPaste);
  const kinds = el('div', { class: 'b-feedback-kinds' });
  function paintKind() {
    const entries = [
      { id: 'bug', title: 'Bug report', detail: 'Something broke', tone: 'plum', glyph: 'bug' },
      { id: 'feature', title: 'Feature request', detail: 'Idea or tweak', tone: 'teal', glyph: 'sparkles' },
    ];
    kinds.replaceChildren(...entries.map((entry) => tile({ tone: entry.tone, art: 'ab', tall: true, pad: 'lg',
      selected: kind === entry.id, class: 'b-feedback-kind',
      attrs: { 'aria-label': entry.title, 'aria-pressed': String(kind === entry.id) },
      click: () => {
        kind = entry.id; paintKind();
        kinds.querySelector('[aria-pressed="true"]')?.focus({ preventScroll: true });
      } },
    el('div', { class: 'b-feedback-kind__head' }, icon(entry.glyph, 44),
      el('span', { class: `b-feedback-kind__choice${kind === entry.id ? ' is-active' : ''}`, 'aria-hidden': 'true' })),
    el('strong', { text: entry.title }), hint(entry.detail))));
  }
  paintKind();
  const submit = btn('Send to the team', { icon: 'send', bareIcon: true, wide: true, disabled: true, onClick: async () => {
    if (sending) return;
    const submittedMessage = message.value;
    const submittedKind = kind;
    const submittedImage = image;
    const text = submittedMessage.trim();
    if (text.length < 3) { status.textContent = 'Write a little more so the team can act on it.'; return; }
    sending = true; submit.disabled = true; status.textContent = '';
    try {
      await sendFeedback({ kind: submittedKind, message: text, ...(submittedImage ? { imageDataUrl: submittedImage } : {}) });
      ctx.toast(submittedKind === 'bug' ? 'Bug report sent — thank you!' : 'Feature request sent — thank you!', { tone: 'ok' });
      // Keep any draft edits or replacement attachment made while the phone was sending.
      if (message.value === submittedMessage) { message.value = ''; counter.textContent = `0 / ${MAX_MESSAGE}`; }
      if (image === submittedImage) setImage(null);
      status.textContent = 'Sent to the team';
    } catch (error) {
      status.textContent = error.message || 'The report could not reach the team.';
    } finally { sending = false; submit.disabled = message.value.trim().length < 3; }
  } });
  message.addEventListener('input', () => {
    counter.textContent = `${message.value.length} / ${MAX_MESSAGE}`;
    status.textContent = '';
    submit.disabled = sending || message.value.trim().length < 3;
  });
  // One centred column, in the order a report is written: kind, message, then
  // the screenshot controls *under* the message — they act on it, so they sit
  // with it instead of in a second column across the page.
  page.append(
    eyebrow('Straight to the team'),
    titleRow('Feedback'),
    hint('Report a bug or ask for a new feature. The report, screenshot, device model and app version go to the team.'),
    el('div', { class: 'b-feedback-body' },
      el('div', { class: 'b-stack b-feedback-compose' },
        kinds,
        tile({ wide: true, pad: 'lg', class: 'b-feedback-message' },
          el('div', { class: 'b-row b-row--between' }, label('Message'), counter), message),
        el('div', { class: 'b-stack b-feedback-attachment' },
          el('div', { class: 'b-feedback-attachment__grid' },
            tile({ tone: 'navy', art: 'bc', pad: 'lg', class: 'b-feedback-attachment__tile',
              attrs: { 'aria-label': 'Attach a screenshot' }, click: () => picker.click() },
            icon('image', 40), el('strong', { text: 'Attach a screenshot' }), attachmentHint),
            tile({ tone: 'violet', art: 'ab', pad: 'lg', class: 'b-feedback-attachment__tile',
              attrs: { 'aria-label': 'Paste screenshot' }, click: pasteImage },
            icon('copy', 40), el('strong', { text: 'Paste screenshot' }), hint('From the clipboard'))),
          picker, preview, remove))),
    hint('Only the team sees this — nobody else.'), status, submit);
  return { node: page, dispose: () => page.removeEventListener('paste', onPaste) };
}
