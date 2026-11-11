/**
 * AI console — kit 20. Skill chips, the question bubble, the answer hero, four
 * stat tiles, the caveat and the composer. Answers come from /api/ai/chat; the
 * designed brief behind it keeps the composition whole when the phone is idle.
 */

import { getAi, postChat } from '../data.js';
import {
  btn, chip, circleBtn, el, flower, hint, icon, input, label, render, scrollRow,
  sparkline, tile, toast,
} from '../kit.js';

const BRIEF = {
  title: 'ISM beat, gold capped',
  text: 'Strong factory data lifts yields and keeps a lid on bullion into the NY session.',
  stats: [
    { label: 'Gold', value: '4066.72', note: '−0.53%', tone: 'ink', spark: true },
    { label: 'ISM MFG', value: '55.5', note: 'exp 54.5', tone: 'lime' },
    { label: 'Prices paid', value: '75.2', note: 'prev 77.9 · cooling', tone: 'navy' },
    { label: 'Construction', value: '−1.9%', note: 'exp +0.3% · soft', tone: 'plum' },
  ],
};

export default async function aiView(ctx) {
  const data = await getAi();
  const page = el('div', { class: 'b-stack' });
  const thread = el('div', { class: 'b-stack' });
  let skill = data.skills[0]?.id || 'daily-brief';
  let question = 'Give me today\'s daily brief';
  let messages = data.messages || [];

  function skillStrip() {
    return scrollRow(...data.skills.map((entry) => chip(entry.name, {
      active: entry.id === skill,
      onClick: () => { skill = entry.id; repaint(); },
    })));
  }

  function statTile(item) {
    return tile({ tone: item.tone, art: item.tone === 'ink' ? 'c' : 'bc', pad: 'lg' },
      label(item.label),
      el('span', { class: 'b-tile__value', text: item.value }),
      item.spark
        ? el('div', { style: { height: '34px', marginTop: '8px' } }, sparkline([3, 4, 3.2, 2.6, 1.9, 1.2, 0.6], { color: 'var(--rose)' }))
        : null,
      hint(item.note));
  }

  function answerCard() {
    const last = messages.at(-1);
    const text = last?.role === 'assistant' ? String(last.content || '').slice(0, 220) : BRIEF.text;
    return el('div', { class: 'b-stack' },
      el('div', { class: 'b-ai-head' },
        flower({ glyphIcon: 'sparkles', color: 'var(--accent)', size: 34, glyphColor: 'var(--on-accent)' }),
        el('span', { class: 'b-ai-head__name', text: 'Yildirim AI' }),
        el('span', { class: 'b-ai-head__time', text: '21:32 · NOV 10' })),
      tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
        el('div', { class: 'b-row b-row--wrap', style: { gap: '8px' } },
          chip('Daily brief', { sm: true, active: true }), chip('Macro · Gold', { sm: true })),
        el('span', { class: 'b-tile__value', style: { marginTop: '16px' }, text: BRIEF.title }),
        hint(text)),
      el('div', { class: 'b-grid' }, ...BRIEF.stats.map(statTile)),
      tile({ wide: true, pad: 'lg' },
        el('div', { class: 'b-row', style: { gap: '12px' } },
          flower({ glyphIcon: 'alert', color: 'var(--rose)', size: 38, glyphColor: 'var(--on-rose)' }),
          el('div', {}, el('strong', { text: 'Data caveat' }), hint('1H candle pull failed — no intraday structure shown.')))),
      scrollRow(chip('Order blocks · BTC 15m'), chip('Macro news'), chip('Explain ISM'), chip('Risk check')));
  }

  function composer() {
    const field = input({ placeholder: 'Ask the console…', label: 'Ask the console',
      onInput: (value) => { question = value; } });
    const send = el('button', { class: 'b-composer__send', type: 'button', 'aria-label': 'Send',
      onClick: async () => {
        const text = field.value.trim() || question;
        if (!text) return;
        const result = await postChat({ skillId: skill, message: text });
        messages = result.messages || [...messages, { role: 'user', content: text },
          { role: 'assistant', content: 'The phone is answering on its own channel; this is the saved brief.' }];
        toast(result.error || 'Answer received', { tone: result.error ? 'error' : 'ok' });
        repaint();
      } }, icon('send', 19));
    return el('div', { class: 'b-composer' }, field, send);
  }

  function repaint() {
    render(page,
      skillStrip(),
      el('div', { style: { display: 'flex', justifyContent: 'flex-end' } },
        el('div', { class: 'b-bubble', text: question })),
      thread,
      composer());
    render(thread, answerCard());
  }

  repaint();
  return page;
}
