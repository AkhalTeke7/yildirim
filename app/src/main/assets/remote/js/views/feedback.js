/**
 * Feedback — a bug report (with a screenshot) or a feature request, straight to the team.
 *
 * Posts `POST /api/feedback`; the phone re-decodes and re-encodes any attached image so it
 * always fits the admin Worker's cap, and tags the report with the phone's device id and
 * app version — both are only reachable by the team through the admin panel.
 */

import { api } from '../api.js';
import { button, el, icon, mono, pill, render, sectionLabel, state, toast } from '../ui.js';

const MAX_MESSAGE = 4000;
const MAX_IMAGE_CHARS = 3_400_000; // comfortably under the phone's 4M-char body limit

export default async function feedbackView(ctx, container, feature) {
  const page = el('div', { class: 'feedback-page' });
  render(container, header(feature), page);

  const draft = { kind: 'bug', message: '', image: null, sending: false };
  let previewUrl = '';

  const counter = el('span', { class: 'hint', text: '0 / ' + MAX_MESSAGE });
  const message = el('textarea', {
    class: 'feedback-message', rows: 5, maxlength: MAX_MESSAGE, dir: 'auto',
    placeholder: 'What happened? What did you expect? Steps to reproduce help a lot.',
    'aria-label': 'Your feedback',
    onInput: (event) => {
      draft.message = event.target.value;
      counter.textContent = `${event.target.value.length} / ${MAX_MESSAGE}`;
      errorLine.textContent = '';
    },
  });

  const errorLine = el('p', { class: 'feedback-error', role: 'alert' });

  const bugBtn = el('button', { class: 'feedback-kind is-on', type: 'button', 'aria-pressed': 'true' }, el('span', {}, '🐞'), el('span', { text: 'Bug report' }));
  const featureBtn = el('button', { class: 'feedback-kind', type: 'button', 'aria-pressed': 'false' }, el('span', {}, '✨'), el('span', { text: 'Feature request' }));
  const pickKind = (kind) => {
    draft.kind = kind;
    bugBtn.classList.toggle('is-on', kind === 'bug');
    featureBtn.classList.toggle('is-on', kind === 'feature');
    bugBtn.setAttribute('aria-pressed', String(kind === 'bug'));
    featureBtn.setAttribute('aria-pressed', String(kind === 'feature'));
    message.placeholder = kind === 'bug'
      ? 'What happened? What did you expect? Steps to reproduce help a lot.'
      : 'What should the app be able to do? Who is it for?';
  };
  bugBtn.addEventListener('click', () => pickKind('bug'));
  featureBtn.addEventListener('click', () => pickKind('feature'));

  /* ------------------------------------------------------- image attaching */

  const dropTitle = el('span', { class: 'journal-drop__title', text: 'Attach a screenshot' });
  const dropHint = el('span', { class: 'journal-drop__hint', text: 'PNG or JPG — re-encoded on the phone before it is sent' });
  const preview = el('img', { class: 'feedback-preview', alt: 'Screenshot to attach', hidden: true });
  const drop = el('label', { class: 'journal-drop', 'data-state': 'empty' },
    el('span', { class: 'journal-drop__icon' }, icon('upload', 16)),
    el('span', { class: 'journal-drop__body' }, dropTitle, dropHint),
    el('span', { class: 'journal-drop__action', text: 'Browse' }));
  const file = el('input', {
    type: 'file', class: 'journal-drop__input', accept: 'image/*', 'aria-label': 'Attach a screenshot',
    onChange: (event) => attach(event.target.files?.[0]),
  });
  drop.appendChild(file);
  const clearImage = el('button', { class: 'button button--ghost button--small', type: 'button', text: 'Remove screenshot', onClick: () => setImage(null) });

  function setImage(dataUrl) {
    draft.image = dataUrl;
    previewUrl = dataUrl || '';
    if (dataUrl) {
      preview.src = dataUrl;
      preview.hidden = false;
      drop.dataset.state = 'filled';
      dropTitle.textContent = 'Screenshot attached';
      dropHint.textContent = 'Click to choose another one';
      clearImage.hidden = false;
    } else {
      preview.removeAttribute('src');
      preview.hidden = true;
      drop.dataset.state = 'empty';
      dropTitle.textContent = 'Attach a screenshot';
      dropHint.textContent = 'PNG or JPG — re-encoded on the phone before it is sent';
      clearImage.hidden = true;
      file.value = '';
    }
  }
  clearImage.hidden = true;

  async function attach(picked) {
    if (!picked) return;
    errorLine.textContent = '';
    try {
      setImage(await downscale(picked));
    } catch (error) {
      errorLine.textContent = error.message || 'That image could not be read.';
    }
  }

  /** Canvas re-encode: long edge ≤1600px, JPEG quality stepped down until it fits. */
  async function downscale(picked) {
    const bitmap = await createImageBitmap(picked);
    const scaleTo = (limit) => {
      const longEdge = Math.max(bitmap.width, bitmap.height);
      const scale = Math.min(1, limit / longEdge);
      return { width: Math.max(1, Math.round(bitmap.width * scale)), height: Math.max(1, Math.round(bitmap.height * scale)) };
    };
    for (const [limit, quality] of [[1600, 0.82], [1600, 0.6], [1200, 0.72], [900, 0.66]]) {
      const { width, height } = scaleTo(limit);
      const canvas = document.createElement('canvas');
      canvas.width = width; canvas.height = height;
      canvas.getContext('2d').drawImage(bitmap, 0, 0, width, height);
      const url = canvas.toDataURL('image/jpeg', quality);
      if (url.length <= MAX_IMAGE_CHARS) return url;
    }
    throw new Error('That screenshot is too big even after resizing — crop it and try again.');
  }

  /* -------------------------------------------------------------- submit */

  const submit = button('Send to the team', {
    icon: 'send',
    onClick: async () => {
      if (draft.sending) return;
      const text = draft.message.trim();
      if (text.length < 3) {
        errorLine.textContent = 'Write a little more so the team can act on it.';
        return;
      }
      draft.sending = true;
      submit.disabled = true;
      errorLine.textContent = '';
      try {
        await api.post('/api/feedback', {
          kind: draft.kind,
          message: text,
          ...(draft.image ? { imageDataUrl: draft.image } : {}),
        });
        toast(draft.kind === 'bug' ? 'Bug report sent — thank you!' : 'Feature request sent — thank you!');
        draft.message = '';
        message.value = '';
        counter.textContent = `0 / ${MAX_MESSAGE}`;
        setImage(null);
      } catch (error) {
        errorLine.textContent = error.message || 'The report could not reach the team. Try again in a moment.';
      } finally {
        draft.sending = false;
        submit.disabled = false;
      }
    },
  });

  render(page,
    el('div', { class: 'feedback-card' },
      el('p', { class: 'hint', text: 'Straight to the Yildirim team. Your device model, Android version and app version ride along with the report.' }),
      el('div', { class: 'feedback-kinds', role: 'group', 'aria-label': 'What is this about?' }, bugBtn, featureBtn),
      message,
      el('div', { class: 'row row--wrap row--between' }, mono('Screenshot optional'), counter),
      drop,
      preview,
      clearImage,
      errorLine,
      el('div', { class: 'row' }, submit)));

  return () => { if (previewUrl) URL.revokeObjectURL(previewUrl); };
}

function header(feature) {
  return el('div', { class: 'stack', style: { gap: '4px' } },
    sectionLabel(feature.rune || '𐰰', feature.title || 'Feedback'),
    el('div', { class: 'row row--wrap' },
      el('span', { class: 'hint grow', text: feature.summary || '' }),
      pill(`mirrors ${feature.screen || 'FeedbackScreen'}`)));
}
