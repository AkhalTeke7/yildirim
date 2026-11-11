/**
 * Feedback — kit 25. Two selectable tiles, a big message box, two attachment
 * tiles and the quiet send bar. The screenshot/device fields are the phone's
 * own /api/feedback contract, wrapped in the kit's tiles.
 */

import { sendFeedback } from '../data.js';
import {
  btn, el, eyebrow, flower, hint, icon, label, render, textarea, tile, titleRow,
} from '../kit.js';

export default async function feedbackView(ctx) {
  let kind = 'bug';
  let message = '';
  let attachment = null;
  const counter = el('span', { class: 'b-mono', text: '0 / 4000' });
  const page = el('div', { class: 'b-stack' });
  const content = el('div', { class: 'b-stack' });

  function kindTile(id, title, glyph, tone) {
    return tile({
      tone, selected: kind === id, art: 'ab', pad: 'lg', click: () => { kind = id; repaint(); },
    },
      el('div', { class: 'b-row b-row--between' },
        flower({ glyphIcon: glyph, color: id === 'bug' ? 'var(--rose)' : 'var(--mint)', size: 48,
          glyphColor: 'var(--on-rose)' }),
        kind === id ? el('span', { class: 'b-theme-card__check' }, icon('check', 16)) : null),
      el('span', { class: 'b-tile__value b-tile__value--md', style: { marginTop: '26px' }, text: title }));
  }

  function repaint() {
    render(page,
      eyebrow('Straight to the team'),
      titleRow('Feedback'),
      hint('Report a bug or ask for a new feature. The report, the screenshot, your device model and app version go to the team.'),
      content);
    render(content,
      el('div', { class: 'b-grid' },
        kindTile('bug', 'Bug report', 'bug', 'plum'),
        kindTile('feature', 'Feature request', 'sparkles', 'teal')),
      tile({ wide: true, pad: 'lg' },
        el('div', { class: 'b-row b-row--between' }, label('Message'), counter),
        textarea({ placeholder: 'What happened?', onInput: (value) => {
          message = value;
          counter.textContent = `${value.length} / 4000`;
        } })),
      el('div', { class: 'b-grid' },
        tile({ tone: 'navy', art: 'bc', pad: 'lg', click: () => { attachment = 'file'; repaint(); } },
          icon('image', 22),
          el('span', { class: 'b-tile__value b-tile__value--md', text: 'Attach a screenshot' }),
          hint(attachment === 'file' ? 'Screenshot attached' : 'PNG or JPEG')),
        tile({ tone: 'violet', art: 'ab', pad: 'lg', click: () => { attachment = 'paste'; repaint(); } },
          icon('copy', 22),
          el('span', { class: 'b-tile__value b-tile__value--md', text: 'Paste screenshot' }),
          hint(attachment === 'paste' ? 'From the clipboard' : 'From the clipboard'))),
      hint('🔒 Only the team sees this — nobody else.'),
      btn('Send to the team', { icon: 'send', wide: true, disabled: !message.trim(), onClick: async (event) => {
        event.currentTarget.disabled = true;
        const result = await sendFeedback({ kind: kind === 'bug' ? 'bug' : 'feature', message });
        ctx.toast(result.error || 'Sent to the team', { tone: result.error ? 'error' : 'ok' });
        event.currentTarget.disabled = false;
        if (!result.error) { message = ''; counter.textContent = '0 / 4000'; repaint(); }
      } }));
  }

  repaint();
  return page;
}
