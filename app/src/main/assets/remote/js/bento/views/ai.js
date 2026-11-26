import { openProvider } from './settings.js';
import { region, renderWorkspace } from '../desktop.js';
/**
 * AI console — skills, threads, streaming turns, proposals and provider keys.
 *
 * The phone runs `AiChatRunner` from `POST /api/ai/chat`; deltas, rounds, tools
 * and proposals arrive over the same WebSocket bus Classic listens to. All
 * writes use Classic's endpoints; key masking follows the phone's rule: a
 * blank key keeps the stored one, `clear` removes it.
 */
import { markdown } from '../../markdown.js';
import {
  report, getSkills, getProviders, getThread, postChat, clearThread,
  clearMessages, exportAi, saveSkill, deleteSkill,
  activateProvider, saveAlert,
} from '../actions.js';
import {
  appIcon, btn, chip, circleBtn, el, hint, icon, input, label, mono, openSheet, render,
  svgEl, textarea, tile, titleRow, flower,
} from '../kit.js';

const SKILL_PROMPTS = {
  'daily-brief': [
    ['Build today’s cross-market brief', 'Three drivers, upcoming catalysts, and an impact table for Gold, indices, FX and BTC.'],
    ['Which catalysts matter most today?', 'Rank today’s market-moving events and explain what would change the current bias.'],
    ['Compare risk across the major markets', 'Compare Gold, NASDAQ, S&P 500, EUR/USD, GBP/USD and BTC/USD in a concise daily brief.'],
  ],
  'global-macro': [
    ['Which macro forces are moving markets?', 'Connect the latest growth, inflation, central-bank and geopolitical signals to risk appetite.'],
    ['Map the dollar, yields and risk appetite', 'Explain the cross-asset relationships and identify the key turning points to watch.'],
    ['Where are regional narratives diverging?', 'Compare the US, Europe and Asia macro outlooks and their likely market impact.'],
  ],
  'market-analyst': [
    ['Read the current structure on Gold / USD', 'Give the bias, important levels and invalidation for Gold / USD.'],
    ['Where is momentum shifting on NASDAQ / USD?', 'Assess momentum, divergence and session flow, then name the levels that matter.'],
    ['Map key levels on BTC / USD for the week', 'Build a weekly roadmap with support, resistance and a clear invalidation point.'],
  ],
  'alert-architect': [
    ['Draft a precise alert plan for Gold / USD', 'Suggest a level, direction and confirmation rule; explain what invalidates the alert.'],
    ['Which level invalidates this BTC setup?', 'Review the setup and propose a useful invalidation alert without placing a trade.'],
    ['Build a confirmation checklist for EUR / USD', 'Recommend clear trigger conditions and a practical alert note for the pair.'],
  ],
  'journal-coach': [
    ['Review my latest trade for process', 'Separate decision quality from outcome and give me one specific improvement.'],
    ['Which habit is costing me the most?', 'Look for recurring execution mistakes and suggest a measurable practice.'],
    ['Turn a losing trade into a practice plan', 'Help me identify the lesson, the rule to keep, and one action for my next session.'],
  ],
  'macro-news': [
    ['What high-impact events are ahead?', 'Summarize the next important releases and the markets most exposed to them.'],
    ['Explain the reaction to the latest release', 'Compare actual with expectations and describe what the market repriced.'],
    ['Which headlines could change the bias?', 'Rank the macro headlines that could alter the current market narrative.'],
  ],
  'order-blocks': [
    ['Find fresh order blocks on BTC / USD 15m', 'Use recent candles to identify valid, unmitigated zones and their invalidation.'],
    ['Which zones are still valid and unmitigated?', 'Check the latest structure and distinguish actionable zones from those already traded through.'],
    ['Compare Tier A and Tier B setups', 'Explain the quality, risk and confirmation needed for the strongest order-block setups.'],
  ],
};
function promptsForSkill(skill) {
  if (SKILL_PROMPTS[skill?.id]) return SKILL_PROMPTS[skill.id];
  const name = skill?.name || 'This skill';
  const focus = skill?.tagline || name;
  return [
    [`How can ${name} help with this market?`, `Apply ${name} to the current market and explain the most useful next step.`],
    [`Apply ${name} to Gold / USD`, `Use the ${focus} approach to assess Gold / USD, including risks and invalidation.`],
    [`Build a ${focus} checklist`, `Give me a concise, practical checklist using the instructions for ${name}.`],
  ];
}

// The seven core skills keep recognisable motifs and colours. Custom skills
// receive a stable motif rather than all falling back to the same decoration.
const CORE_SKILL_ART = { 'daily-brief': 0, 'global-macro': 1, 'market-analyst': 2,
  'alert-architect': 3, 'journal-coach': 4, 'macro-news': 5, 'order-blocks': 6 };
const SKILL_GLYPHS = { 'daily-brief': 'sparkles', 'global-macro': 'globe', 'market-analyst': 'candles',
  'alert-architect': 'bell', 'journal-coach': 'journal', 'macro-news': 'news', 'order-blocks': 'grid' };
// The mobile reference gives every core skill its own warm card voice. Custom
// skills inherit a stable palette from their app-generated ID, never mock data.
const SKILL_PALETTES = [
  { from: '#F7F6F2', to: '#E9E7E0', ink: '#1B1B22', badge: '#FFFFFF', badgeInk: '#1B1B22' },
  { from: '#6B8399', to: '#4E6478', ink: '#FFFFFF', badge: '#17171F', badgeInk: '#F5F5F8' },
  { from: '#7B9C8B', to: '#5A7C6C', ink: '#FFFFFF', badge: '#17171F', badgeInk: '#F5F5F8' },
  { from: '#B98D9A', to: '#926C79', ink: '#FFFFFF', badge: '#17171F', badgeInk: '#F5F5F8' },
  { from: '#BBA9EB', to: '#9A88D0', ink: '#211B2F', badge: '#17171F', badgeInk: '#F5F5F8' },
  { from: '#A8907E', to: '#826C5D', ink: '#FFFFFF', badge: '#17171F', badgeInk: '#F5F5F8' },
  { from: '#9EA47C', to: '#7C8260', ink: '#1B1B22', badge: '#17171F', badgeInk: '#F5F5F8' },
];
const MODEL_LABELS = {
  'dossier-demo': 'Dossier Demo',
  'claude-sonnet-4-5': 'Claude Sonnet 4.5',
  'claude-haiku-4-5': 'Claude Haiku 4.5',
  'claude-opus-4-1': 'Claude Opus 4.1',
};
function aiModelLabel(provider) {
  const model = String(provider?.model || provider?.defaultModel || '').trim();
  return MODEL_LABELS[model.toLowerCase()] || model || provider?.name || 'Choose model';
}
function aiReplyName(provider) {
  const model = String(provider?.model || provider?.defaultModel || '').toLowerCase();
  return provider?.id === 'anthropic' || model.startsWith('claude-') ? 'Claude' : provider?.name || 'AI';
}
function skillStyle(id) {
  if (Object.hasOwn(CORE_SKILL_ART, id)) return CORE_SKILL_ART[id];
  let hash = 2166136261;
  const value = String(id || '');
  for (let i = 0; i < value.length; i += 1) hash = Math.imul(hash ^ value.charCodeAt(i), 16777619) >>> 0;
  return hash % 7;
}
function skillArt(index) {
  const common = { fill: 'none', stroke: 'currentColor', 'stroke-width': 2, 'stroke-linecap': 'round', 'stroke-linejoin': 'round' };
  const patterns = [
    () => [14, 24, 34].map((r) => svgEl('circle', { cx: 50, cy: 60, r, ...common })),
    () => [svgEl('circle', { cx: 50, cy: 45, r: 36, ...common }),
      svgEl('ellipse', { cx: 50, cy: 45, rx: 17, ry: 36, ...common }),
      svgEl('path', { d: 'M14 45h72', ...common })],
    () => [25, 45, 65].flatMap((x, i) => [svgEl('path', { d: `M${x} 12v65`, ...common }),
      svgEl('rect', { x: x - 5, y: 25 + i * 7, width: 10, height: 25, rx: 3, fill: 'currentColor' })]),
    () => [18, 28, 38].map((r) => svgEl('path', { d: `M12 ${80 - r}a${r} ${r} 0 0 1 ${r} -${r}`, ...common })),
    () => [20, 39, 58].map((y, i) => svgEl('rect', { x: 14 + i * 5, y, width: 58 - i * 5, height: 10, rx: 5, ...common })),
    () => [20, 34, 48, 62].map((y, i) => svgEl('path', { d: `M${14 + i * 3} ${y}h${62 - i * 6}`, ...common })),
    () => [0, 1, 2, 3].map((i) => svgEl('rect', { x: 17 + i % 2 * 27, y: 17 + Math.floor(i / 2) * 27, width: 20, height: 20, rx: 5, ...common })),
  ];
  return svgEl('svg', { class: 'b-ai-skill__pattern', viewBox: '0 0 90 90', 'aria-hidden': 'true', 'data-pattern': index }, ...patterns[index]());
}

export default async function aiView(ctx) {
  const page = el('div', { class: 'b-stack b-chat-workspace' });
  const threadRoot = el('div', { class: 'b-stack b-chat-thread', role: 'log', 'aria-label': 'Conversation' });
  const providerDetails = el('div', { class: 'b-desktop-only b-ai-provider-details' });
  threadRoot.addEventListener('scroll', () => {
    followingBottom = threadRoot.scrollHeight - threadRoot.clientHeight - threadRoot.scrollTop < 80;
  }, { passive: true });
  let skills = [];
  let providers = [];
  let active = null;
  let activeProvider = 'demo';
  let messages = [];
  let proposals = [];
  let streaming = null;
  let sending = false;
  let draft = '';
  let composer = null;
  let disposed = false;
  let followingBottom = true;
  // AI-motion deck — the four cards of the motion board, stacked newest on top.
  // Only the phase the turn is actually in carries motion; the deck unmounts
  // entirely once the turn completes (plain Bento chat remains).
  let deckNode = null;
  let deckStack = [];
  let deckLive = {};
  let threadGeneration = 0;
  let skillsGeneration = 0;
  let providersGeneration = 0;

  async function loadSkills() {
    const ticket = ++skillsGeneration;
    const payload = await getSkills();
    if (disposed || ticket !== skillsGeneration) return false;
    const previous = active;
    skills = payload.skills || [];
    if (!active || !skills.some((skill) => skill.id === active)) active = skills[0]?.id || null;
    if (active !== previous) {
      ++threadGeneration;
      messages = []; proposals = []; streaming = null; followingBottom = true;
    }
    paint();
    return active !== previous;
  }
  async function loadProviders() {
    const ticket = ++providersGeneration;
    const payload = await getProviders();
    if (disposed || ticket !== providersGeneration) return;
    providers = payload.providers || [];
    activeProvider = payload.active || 'demo';
    paint();
  }
  async function loadThread() {
    const ticket = ++threadGeneration;
    const skillId = active;
    if (!skillId) { messages = []; paint(); return; }
    const payload = await getThread(skillId);
    if (disposed || ticket !== threadGeneration || active !== skillId) return;
    messages = payload.messages || [];
    proposals = [];
    paint();
  }

  function skillCard(entry) {
    const builtin = Boolean(entry.builtin || entry.builtIn);
    const pattern = skillStyle(entry.id);
    const palette = SKILL_PALETTES[pattern];
    const name = entry.name || entry.id;
    const activeSkill = entry.id === active;
    const remove = async () => {
      if (sending) { ctx.toast('Wait for the current reply before deleting a skill'); return; }
      const answer = await report(ctx, () => deleteSkill(entry.id), 'Skill deleted');
      if (answer.ok && !disposed) {
        if (active === entry.id) {
          active = null; ++threadGeneration;
          messages = []; proposals = []; streaming = null; followingBottom = true;
          paint();
        }
        await loadSkills();
        await loadThread();
      }
    };
    return tile({ wide: true, pad: 'sm', class: `b-ai-skill${activeSkill ? ' is-active' : ''}`,
      style: { background: `linear-gradient(120deg, ${palette.from}, ${palette.to})`, color: palette.ink,
        boxShadow: activeSkill ? '0 0 0 2px var(--accent)' : 'none' },
      attrs: { 'data-skill': entry.id, 'data-pattern': String(pattern) } },
      skillArt(pattern),
      el('button', { class: 'b-ai-skill__select', type: 'button', 'aria-label': name,
        'aria-pressed': String(activeSkill), onClick: () => {
          if (sending) { ctx.toast('Wait for the current reply before changing skill'); return; }
          if (activeSkill) return;
          active = entry.id; ++threadGeneration;
          messages = []; proposals = []; streaming = null; followingBottom = true;
          paint();
          loadThread().catch((error) => { if (!disposed) ctx.toast(error.message, { tone: 'error' }); });
        } },
        el('span', { class: 'b-ai-skill-flower' }, flower({ glyphIcon: SKILL_GLYPHS[entry.id] || 'sparkles',
          color: palette.badge, glyphColor: palette.badgeInk, size: 40, glyphScale: 1.8 })),
        el('span', { class: 'b-ai-skill__text' }, el('strong', { text: name }), mono(builtin ? 'CORE' : 'CUSTOM'))),
      builtin ? null : circleBtn('trash', { size: 'sm', class: 'b-ai-skill__delete', label: `Delete ${name}`, onClick: remove }));
  }

  function addSkillCard() {
    return el('button', { class: 'b-ai-skill-add', type: 'button', 'aria-label': 'Add a skill', onClick: skillSheet },
      el('span', { class: 'b-ai-skill-add__icon', 'aria-hidden': 'true', text: '+' }),
      el('span', { class: 'b-ai-skill-add__copy' },
        el('strong', { text: 'Add a skill' }),
        el('small', { text: 'Create or connect your own' })));
  }

  function composerRoot() {
    const currentSkill = skills.find((entry) => entry.id === active);
    const provider = providers.find((entry) => entry.id === activeProvider);
    const model = aiModelLabel(provider);
    const text = textarea({
      value: draft,
      label: 'Message',
      class: 'b-ai-composer__field',
      placeholder: `Reply to ${aiReplyName(provider)}…`,
    });
    text.addEventListener('input', () => { draft = text.value; });
    text.addEventListener('keydown', (event) => {
      if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
        event.preventDefault();
        send(text);
      }
    });
    const addButton = el('button', {
      class: 'b-ai-composer__add', type: 'button', 'aria-label': 'More AI actions', onClick: toolsSheet,
    }, icon('plus', 20, { bare: true }));
    const modelButton = el('button', {
      class: 'b-ai-composer__model', type: 'button', title: 'Change AI provider or model', onClick: providerSheet,
    }, el('span', { text: model }), icon('chevronDown', 16, { bare: true }));
    const sendButton = el('button', {
      class: 'b-ai-composer__send', type: 'button', 'aria-label': 'Send',
      disabled: sending || !active, onClick: () => send(text),
    }, icon('arrowUp', 20, { bare: true }));
    composer = { input: text, sendButton };
    return el('div', { class: 'b-ai-composer' },
      el('div', { class: 'b-ai-composer__meta' },
        el('span', { class: 'b-ai-composer__skill' },
          icon('sparkles', 14, { bare: true }),
          el('span', { text: currentSkill?.name || 'Choose a skill' })),
        el('span', { class: 'b-ai-composer__dot', 'aria-hidden': 'true' }),
        el('span', { class: 'b-ai-composer__tagline', text: currentSkill?.tagline || 'Select a skill to start a conversation.' })),
      text,
      el('div', { class: 'b-ai-composer__actions' }, addButton, modelButton, sendButton));
  }

  function paint() {
    if (disposed) return;
    const skillCount = String(skills.length).padStart(2, '0');
    renderWorkspace(page, 'ai',
      region('heading', titleRow('AI console', { right: circleBtn('sliders', { size: 'sm', variant: 'plain', label: 'AI tools', onClick: toolsSheet }) })),
      region('provider', providerDetails),
      region('skills',
        el('div', { class: 'b-ai-skills-heading' }, label('Skills'), mono(`${skillCount} ACTIVE`)),
        el('div', { class: 'b-ai-skill-list', role: 'group', 'aria-label': 'Choose an AI skill' },
          ...skills.map(skillCard), addSkillCard())),
      region('conversation', tile({ wide: true, pad: 'lg', class: 'b-ai-conversation' },
        threadRoot, composerRoot())));
    paintThread();
  }

  // Keep Classic’s complete safe Markdown grammar inside conversational bubbles.
  function reportContent(content) { return markdown(content || ''); }
  function messageTime(value) {
    if (value == null || value === '') return '';
    const numeric = Number(value);
    const date = new Date(Number.isFinite(numeric) ? numeric : value);
    return Number.isNaN(date.getTime()) ? '' : date.toLocaleString();
  }
  function paintProviderDetails() {
    const provider = providers.find((entry) => entry.id === activeProvider);
    render(providerDetails,
      tile({ tone: 'lime', art: 'bc', pad: 'lg' }, label('Provider · next reply'),
        flower({ glyphIcon: 'sparkles', color: 'var(--on-accent)', size: 38 }),
        el('h2', { text: provider?.name || activeProvider }),
        mono(provider?.model || provider?.defaultModel || 'Phone default model'),
        chip(provider?.keyless ? 'No key required' : provider?.hasKey ? 'Key saved on phone' : 'Key not configured', { sm: true }),
        btn('Provider keys', { sm: true, variant: 'ghost', onClick: providerSheet })),
      tile({ tone: 'navy', art: 'ab', pad: 'lg' }, label('Keys stay on your phone'),
        hint('Provider changes affect the next reply, not old messages. Saved keys alone do not activate a provider. Model output still needs independent verification.')));
  }
  function turnPhase() {
    if (!streaming) return null;
    if (streaming.text) return 'responding';
    if (streaming.tool) return 'tool';
    if (Array.isArray(streaming.tools) && streaming.tools.length) return 'processing';
    return 'thinking';
  }
  const DECK_CARDS = {
    thinking: { cls: 'b-ai-deck__card--thinking', label: '01 · Thinking', pill: 'Awaiting' },
    processing: { cls: 'b-ai-deck__card--processing', label: '02 · Processing', pill: '' },
    tool: { cls: 'b-ai-deck__card--tool', label: '03 · Tool call', pill: 'Running' },
    responding: { cls: 'b-ai-deck__card--responding', label: '04 · Responding', pill: 'Streaming' },
  };
  const CHECK_SVG = '<svg viewBox="0 0 24 24" width="9" height="9" fill="none" stroke="#10342b" stroke-width="3.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m5 12 5 5 9-10"/></svg>';
  const TERMINAL_SVG = '<svg viewBox="0 0 24 24" width="19" height="19" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m4 7 5 5-5 5"/><path d="M12 17h8"/></svg>';
  function thinkingArt() {
    const wrap = el('div', { class: 'b-ai-think-art', 'aria-hidden': 'true' });
    wrap.innerHTML = '<svg viewBox="0 0 120 80" width="118" height="74" fill="none" aria-hidden="true">'
      + '<circle class="b-ai-ring" cx="60" cy="38" r="21" stroke="#cfc3ff" stroke-width="1.3"/>'
      + '<circle class="b-ai-ring b-ai-ring--2" cx="60" cy="38" r="21" stroke="#cfc3ff" stroke-width="1.3"/>'
      + '<circle class="b-ai-ring b-ai-ring--3" cx="60" cy="38" r="21" stroke="#c8f43c" stroke-width="1.3"/>'
      + '<circle cx="60" cy="38" r="12" fill="#e6e0ff" fill-opacity="0.12"/>'
      + '<g class="b-ai-cloud" fill="#e6e0ff">'
      + '<circle cx="45" cy="29" r="9.4"/><circle cx="60" cy="20.5" r="12.6"/><circle cx="75" cy="29" r="8.8"/>'
      + '<rect x="45" y="25" width="30" height="11"/></g>'
      + '<g class="b-ai-bolt" transform="translate(45 32) scale(1.5)"><path d="M13 3 6 13h5l-1 8 8-11h-5z" fill="#c8f43c"/></g>'
      + '<g class="b-ai-bolt b-ai-bolt--2" transform="translate(67 37) scale(1.12)"><path d="M13 3 6 13h5l-1 8 8-11h-5z" fill="#b9a9ff"/></g>'
      + '</svg>';
    return wrap;
  }
  function processingBody() {
    const tools = (streaming?.tools || []);
    const segs = el('div', { class: 'b-ai-deck__segs' });
    for (let i = 0; i < 3; i += 1) {
      segs.append(el('span', { class: `b-ai-deck__seg${i < tools.length ? ' is-done' : i === tools.length ? ' is-active' : ''}` }));
    }
    const rows = el('div', { class: 'b-ai-deck__steps' });
    tools.slice(-2).forEach((name) => {
      const check = el('span', { class: 'b-ai-deck__check', 'aria-hidden': 'true' });
      check.innerHTML = CHECK_SVG;
      rows.append(el('div', { class: 'b-ai-deck__step' }, check,
        el('span', { class: 'b-ai-deck__step-name', text: name }),
        el('span', { class: 'b-ai-deck__ok', text: 'OK' })));
    });
    rows.append(el('div', { class: 'b-ai-deck__step b-ai-deck__step--now' },
      el('span', { class: 'b-ai-deck__spin', 'aria-hidden': 'true' }),
      el('span', { class: 'b-ai-deck__step-name', text: 'Processing tool results…' }),
      el('span', { class: 'b-ai-deck__now', text: 'NOW' })));
    return el('div', { class: 'b-ai-deck__body' }, segs, rows);
  }
  function toolBody() {
    const count = (streaming?.tools || []).length;
    const nameNode = el('span', { class: 'b-ai-deck__toolname', text: streaming?.tool || 'tool' });
    const callNode = el('span', { class: 'b-ai-deck__chip', text: `Call ${Math.max(count, 1)}` });
    deckLive.toolName = nameNode;
    deckLive.toolCallNo = callNode;
    const term = el('span', { class: 'b-ai-deck__term', 'aria-hidden': 'true' });
    term.innerHTML = TERMINAL_SVG;
    return el('div', { class: 'b-ai-deck__body' },
      el('div', { class: 'b-ai-deck__toolrow' }, term, nameNode),
      el('div', { class: 'b-ai-deck__chips' }, callNode, el('span', { class: 'b-ai-deck__chip', text: 'LOCAL' })),
      el('span', { class: 'b-ai-deck__hint', text: 'Running on your phone' }),
      el('div', { class: 'b-ai-deck__bar' }, el('span', { class: 'b-ai-deck__bar-run' })));
  }
  function respondingBody() {
    const answerNode = el('span', { class: 'b-ai-deck__answer-text', text: streaming?.text || '' });
    deckLive.answerText = answerNode;
    return el('div', { class: 'b-ai-deck__body' },
      el('div', { class: 'b-ai-deck__answer' }, answerNode, el('span', { class: 'b-ai-stream-caret', 'aria-hidden': 'true' })));
  }
  function thinkingBody() {
    return el('div', { class: 'b-ai-deck__body b-ai-deck__body--think' },
      thinkingArt(),
      el('div', { class: 'b-ai-deck__title', text: 'Thinking through your request…' }),
      el('div', { class: 'b-ai-deck__sub', text: 'AWAITING FIRST TOKEN' }),
      el('div', { class: 'b-ai-deck__bar' }, el('span', { class: 'b-ai-deck__bar-run' })));
  }
  function bodyForPhase(phase) {
    if (phase === 'thinking') return thinkingBody();
    if (phase === 'processing') return processingBody();
    if (phase === 'tool') return toolBody();
    return respondingBody();
  }
  function buildDeckCard(phase, { animate = true } = {}) {
    const skin = DECK_CARDS[phase];
    let pillText = skin.pill;
    if (phase === 'processing') {
      const count = (streaming?.tools || []).length;
      pillText = `${count} ${count === 1 ? 'tool' : 'tools'}`;
    }
    const pill = el('span', { class: 'b-ai-deck__pill', text: pillText });
    if (phase === 'processing') deckLive.processingPill = pill;
    const card = el('div', { class: `b-ai-deck__card ${skin.cls}${animate ? ' is-enter' : ''}` },
      el('div', { class: 'b-ai-deck__top' },
        el('span', { class: 'b-ai-deck__label', text: skin.label }),
        pill),
      bodyForPhase(phase),
      el('span', { class: 'b-ai-deck__scrim', 'aria-hidden': 'true' }));
    return card;
  }
  function restackDeck() {
    if (!deckNode) return;
    const cards = [...deckNode.querySelectorAll('.b-ai-deck__card')];
    cards.forEach((card, index) => {
      const depth = cards.length - 1 - index;
      card.style.left = `${depth * 8}px`;
      card.style.right = `${depth * 8}px`;
      card.style.zIndex = String(index + 1);
      card.classList.toggle('is-covered', depth > 0);
      const scrim = card.querySelector('.b-ai-deck__scrim');
      if (scrim) scrim.style.opacity = String(depth * 0.14);
    });
  }
  function resetDeck() { deckNode = null; deckStack = []; deckLive = {}; }
  // Full rebuild — replays the honest phase order for a mid-turn repaint.
  function deckForStreaming() {
    resetDeck();
    const phase = turnPhase();
    if (!phase) return null;
    const tools = streaming?.tools || [];
    const order = ['thinking'];
    if (tools.length || streaming.tool) {
      order.push('tool');
      if (phase === 'processing' || phase === 'responding') order.push('processing');
    }
    if (phase === 'responding') order.push('responding');
    deckNode = el('div', { class: 'b-ai-deck', role: 'status', 'aria-label': 'AI is working on your request' });
    order.slice(0, 4).forEach((entry) => {
      deckStack.push(entry);
      deckNode.append(buildDeckCard(entry, { animate: false }));
    });
    restackDeck();
    return deckNode;
  }
  function pushPhase(phase) {
    if (!deckNode) return;
    deckStack.push(phase);
    if (deckStack.length > 4) deckStack.shift();
    deckNode.append(buildDeckCard(phase, { animate: true }));
    restackDeck();
  }
  function refreshStreaming() {
    if (!streaming) { paintThread(); return; }
    const phase = turnPhase();
    if (!deckNode || !threadRoot.contains(deckNode)) { paintThread(); return; }
    if (deckStack[deckStack.length - 1] !== phase) pushPhase(phase);
    if (phase === 'responding' && deckLive.answerText) {
      deckLive.answerText.textContent = streaming.text || '';
    } else if (phase === 'tool' && deckLive.toolName) {
      deckLive.toolName.textContent = streaming.tool || '';
      if (deckLive.toolCallNo) deckLive.toolCallNo.textContent = `Call ${Math.max((streaming.tools || []).length, 1)}`;
    } else if (phase === 'processing') {
      const count = (streaming.tools || []).length;
      if (deckLive.processingPill) deckLive.processingPill.textContent = `${count} ${count === 1 ? 'tool' : 'tools'}`;
      const card = deckNode.lastElementChild;
      const body = card?.querySelector('.b-ai-deck__body');
      if (body) body.replaceWith(processingBody());
    }
    if (followingBottom) requestAnimationFrame(() => {
      if (!disposed && followingBottom) threadRoot.scrollTop = threadRoot.scrollHeight;
    });
  }
  function proposalCard(proposal, index) {
    return tile({ tone: 'plum', wide: true, pad: 'lg', class: 'b-ai-proposal' },
      el('div', { class: 'b-row b-row--between' }, flower({ glyphIcon: 'bell', color: 'var(--accent)', size: 32 }), label('Proposed alert · review before saving')),
      el('strong', { class: 'b-tile__value b-tile__value--md', text: `${proposal.pair || 'No instrument'} · ${proposal.level ?? 'No level'}` }),
      hint(proposal.note || ''),
      el('div', { class: 'b-row b-row--wrap' },
        btn('Save as alert', { sm: true, disabled: !proposal.pair || !Number.isFinite(Number(proposal.level)) || Number(proposal.level) <= 0, onClick: async () => {
          const answer = await report(ctx, () => saveAlert({
            pair: proposal.pair, target: proposal.level,
            note: proposal.note || `Proposed by the ${active} skill`,
            channel: proposal.channel || 'Phone',
          }), 'Alert armed on the phone');
          if (answer.ok) { proposals.splice(index, 1); paintThread(); }
        } }),
        btn('Dismiss', { sm: true, variant: 'quiet', onClick: () => { proposals.splice(index, 1); paintThread(); } })));
  }
  function paintThread() {
    resetDeck();
    const shouldFollow = followingBottom;
    const previousTop = threadRoot.scrollTop;
    const visibleMessages = messages.filter((message) => String(message.role).toLowerCase() !== 'tool');
    const nodes = visibleMessages.map((message, index) => el('article', {
      class: `b-ai-message b-ai-message--${message.role === 'user' ? 'user' : 'assistant'}${index === visibleMessages.length - 1 ? ' is-latest' : ''}`,
    },
      el('div', { class: 'b-ai-message-meta b-row b-row--between' },
        el('div', { class: 'b-row' }, message.role === 'user' ? flower({ glyphIcon: 'sparkles', color: 'var(--accent)', size: 24 }) : appIcon(28),
          mono(message.role === 'user' ? 'You' : 'Yildirim AI')),
        mono(messageTime(message.time))),
      message.role === 'user' ? el('p', { class: 'b-dossier-prose', text: message.content || '' }) : reportContent(message.content)));
    if (streaming) { const deck = deckForStreaming(); if (deck) nodes.push(deck); }
    if (!visibleMessages.length && !streaming && !proposals.length) {
      const prompts = promptsForSkill(skills.find((entry) => entry.id === active));
      nodes.push(el('section', { class: 'b-ai-welcome' },
        label(`${skills.find((entry) => entry.id === active)?.name || 'AI'} · READY`),
        el('h1', {}, 'What should ', el('em', { text: skills.find((entry) => entry.id === active)?.name || 'the market' }), ' explore?'),
        hint(activeProvider === 'demo'
          ? 'Choose a prompt to add it to your message. Demo replies are examples; activate a provider for live AI.'
          : 'Choose a prompt or write your own. Replies stream securely from your phone.'),
        el('div', { class: 'b-ai-prompts' }, ...prompts.map(([title, description], index) =>
          el('button', { class: 'b-ai-prompt', type: 'button', onClick: () => {
            draft = title;
            if (composer?.input) { composer.input.value = title; composer.input.focus(); }
          } },
          mono(`${String(index + 1).padStart(2, '0')} //`),
          el('strong', { text: title }),
          el('span', { text: description }))))));
    }
    proposals.forEach((proposal, index) => nodes.push(proposalCard(proposal, index)));
    render(threadRoot, ...nodes);
    requestAnimationFrame(() => {
      if (disposed) return;
      if (shouldFollow) {
        threadRoot.scrollTop = threadRoot.scrollHeight;
        followingBottom = true;
      } else threadRoot.scrollTop = Math.min(previousTop, Math.max(0, threadRoot.scrollHeight - threadRoot.clientHeight));
    });
    paintProviderDetails();
  }

  async function send(textNode) {
    const message = (textNode?.value || draft || '').trim();
    if (!message || !active || sending) return;
    const skillId = active;
    ++threadGeneration; // An older thread read must not erase the new turn.
    sending = true;
    followingBottom = true;
    draft = '';
    messages = [...messages, { role: 'user', content: message, time: Date.now() }];
    streaming = { runId: '', skillId: active, text: '', tool: '', tools: [] };
    if (textNode) textNode.value = '';
    if (composer) { composer.sendButton.disabled = true; composer.input.disabled = true; }
    paintThread();
    try {
      const result = await postChat({ skillId, message });
      if (disposed || active !== skillId) return;
      streaming = null;
      messages = result.messages || messages;
      proposals = [...proposals, ...(result.proposals || [])];
      if (result.error) ctx.toast(result.error, { tone: 'error' });
    } catch (error) {
      if (!disposed && active === skillId) {
        streaming = null;
        ctx.toast(error.message, { tone: 'error' });
      }
    } finally {
      sending = false;
      if (textNode) textNode.value = '';
      if (!disposed) paint();
    }
  }

  async function newChat() {
    if (sending || !active) return;
    if (messages.length && !window.confirm('Clear this skill’s thread and start a new chat?')) return;
    const skillId = active;
    ++threadGeneration;
    const answer = await report(ctx, () => clearThread(skillId), 'Thread cleared');
    if (answer.ok && !disposed && active === skillId) { messages = []; proposals = []; followingBottom = true; paint(); }
  }

  async function exportHistory() {
    try {
      const payload = await exportAi();
      const link = el('a', {
        href: URL.createObjectURL(new Blob([JSON.stringify(payload, null, 2)], { type: 'application/json' })),
        download: `ai-history-${new Date().toISOString().slice(0, 10)}.json`,
      });
      link.click();
      window.setTimeout(() => URL.revokeObjectURL(link.href), 1000);
      ctx.toast('Chat history downloaded as JSON', { tone: 'ok' });
    } catch (error) { ctx.toast(error.message, { tone: 'error' }); }
  }

  async function wipeHistory() {
    if (sending) { ctx.toast('A turn is still running', { tone: 'error' }); return; }
    if (!window.confirm('Delete every AI thread on the phone? This cannot be undone.')) return;
    ++threadGeneration;
    const answer = await report(ctx, clearMessages, 'History + cache cleared');
    if (answer.ok && !disposed) { messages = []; proposals = []; streaming = null; followingBottom = true; draft = ''; paint(); }
  }

  function skillSheet() {
    const draftSkill = { name: '', tagline: '', rune: '𐰀', systemPrompt: '' };
    const name = input({ label: 'Name', onInput: (value) => { draftSkill.name = value; } });
    const tagline = input({ label: 'Tagline', onInput: (value) => { draftSkill.tagline = value; } });
    const rune = input({ value: draftSkill.rune, label: 'Rune', onInput: (value) => { draftSkill.rune = value; } });
    const prompt = textarea({ label: 'System prompt', placeholder: 'What this skill is for…',
      onInput: (value) => { draftSkill.systemPrompt = value; } });
    openSheet({ eyebrow: 'AI console', title: 'Custom skill', body: el('div', { class: 'b-stack' },
      tile({ tone: 'teal', pad: 'lg', class: 'b-form-intro' }, label('Skill studio'), hint('An identity and a purpose for your next conversation.')),
      el('div', { class: 'b-grid b-form-grid' }, tile({ pad: 'lg', class: 'b-form-card' }, label('Name'), name),
        tile({ pad: 'lg', class: 'b-form-card' }, label('Tagline'), tagline, label('Rune'), rune)),
      tile({ wide: true, pad: 'lg', class: 'b-form-card' }, label('Instructions'), prompt),
      btn('Create', { icon: 'check', wide: true, onClick: async () => {
        if (!draftSkill.name.trim() || !draftSkill.systemPrompt.trim()) {
          ctx.toast('A name and a system prompt are required', { tone: 'error' });
          return;
        }
        const answer = await report(ctx, () => saveSkill(draftSkill), 'Skill stored on the phone');
        if (answer.ok) { ctx.closeSheet(); await loadSkills(); }
      } })) });
  }

  function toolsSheet() {
    const provider = providers.find((entry) => entry.id === activeProvider);
    openSheet({ eyebrow: 'AI console', title: 'AI tools', body: el('div', { class: 'b-stack' },
      tile({ tone: 'violet', pad: 'lg' }, label('Provider · next reply'),
        el('strong', { class: 'b-tile__value b-tile__value--md', text: provider?.name || activeProvider }),
        hint(`${provider?.model || provider?.defaultModel || 'Phone default model'} · keys stay on the phone`),
        btn('Provider keys', { sm: true, onClick: () => { ctx.closeSheet(); providerSheet(); } })),
      btn('AI provider settings', { wide: true, variant: 'ghost', icon: 'sliders', onClick: () => { ctx.closeSheet(); ctx.go('settings/ai'); } }),
      btn('Custom API endpoint', { wide: true, variant: 'ghost', icon: 'key', onClick: () => { ctx.closeSheet(); ctx.go('settings/ai/custom'); } }),
      btn('New chat', { wide: true, variant: 'ghost', onClick: newChat }),
      btn('New skill', { wide: true, onClick: () => { ctx.closeSheet(); skillSheet(); } }),
      btn('Export history', { wide: true, variant: 'ghost', onClick: exportHistory }),
      btn('Wipe history', { wide: true, variant: 'quiet', onClick: wipeHistory })) });
  }

  function providerSheet() {
    const sheetUi = openSheet({ eyebrow: 'AI console', title: 'Provider keys', body: el('div', { class: 'b-stack' }) });
    const root = sheetUi.body.firstElementChild;
    function repaint() {
      render(root, ...providers.map((provider) => tile({ wide: true, pad: 'lg', class: 'b-provider-choice' },
        label(provider.id === activeProvider ? 'Active connection' : provider.kind === 'demo' ? 'Offline example' : 'Available provider'),
        el('strong', { text: provider.name || provider.id }), hint(provider.hint || ''),
        btn(provider.id === 'custom' ? 'Custom API' : 'Configure', { sm: true, onClick: () => {
          ctx.closeSheet();
          if (provider.id === 'custom') ctx.go('settings/ai/custom');
          else openProvider(ctx, provider, loadProviders);
        } }),
        provider.id !== activeProvider ? btn('Activate', { sm: true, variant: 'ghost', onClick: async () => {
          const answer = await report(ctx, () => activateProvider(provider.id), 'Active provider changed');
          if (answer.ok) { await loadProviders(); repaint(); }
        } }) : chip('Active', { active: true, sm: true }))));

    }
    repaint();
    return sheetUi;
  }

  await Promise.all([loadSkills(), loadProviders()]);
  await loadThread();
  paint();
  const off = [
    ctx.on('ai.delta', (data) => {
      if (!data || data.skillId !== active) return;
      streaming = streaming || { runId: data.runId, skillId: data.skillId, text: '', tool: '', tools: [] };
      streaming.text += data.text || '';
      streaming.tool = '';
      refreshStreaming();
    }),
    ctx.on('ai.round', (data) => {
      if (!data || data.skillId !== active) return;
      streaming = { runId: data.runId, skillId: data.skillId, text: '', tool: '', tools: streaming?.tools || [] };
      refreshStreaming();
    }),
    ctx.on('ai.tool', (data) => {
      if (!data || data.skillId !== active) return;
      const toolName = data.tool || 'local-data';
      streaming = streaming || { runId: data.runId, skillId: data.skillId, text: '', tool: '', tools: [] };
      streaming.tool = toolName;
      streaming.tools = [...(streaming.tools || []), toolName];
      refreshStreaming();
    }),
    ctx.on('ai.proposal', (data) => { if (data?.proposal && (!data.skillId || data.skillId === active)) { proposals.push(data.proposal); paintThread(); } }),
    ctx.on('messages.changed', (data) => {
      if (!data || data.skillId !== active || !Array.isArray(data.messages)) return;
      ++threadGeneration; // The socket is newer than any outstanding GET.
      messages = data.messages;
      followingBottom = true;
      paintThread();
    }),
    ctx.on('skills.changed', () => loadSkills().then((changed) => changed && loadThread()).catch(() => {})),
    ctx.on('settings.changed', (data) => {
      if (data?.activeProvider) { ++providersGeneration; activeProvider = data.activeProvider; paint(); }
    }),
  ];
  return { node: page, dispose: () => {
    disposed = true; ++threadGeneration; ++skillsGeneration; ++providersGeneration;
    off.forEach((dispose) => dispose());
  } };
}
