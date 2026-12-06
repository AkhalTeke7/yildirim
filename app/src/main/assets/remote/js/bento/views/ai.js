import { readableStream } from '../../stream-content.js';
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
import { downscaleImage } from '../../image-downscale.js';
import {
  report, getSkills, getProviders, getThread, postChat,
  clearMessages, exportAi, saveSkill, deleteSkill,
  saveAlert, activateKey,
} from '../actions.js';
import {
  appIcon, btn, chip, circleBtn, el, hint, icon, input, label, mono, openSheet, render,
  svgEl, textarea, tickSvg, tile, flower,
} from '../kit.js';

const SKILL_PROMPTS = {
  'app-guide': [
    ['How do I set the FVG timeframe?', 'Independent timeframe and minimum gap size.'],
    ['How do I enable candle confirmations?', 'Pin bar, engulfing and strong candle.'],
    ['How do I cancel an alert line?', 'Temporary placement versus saved alerts.'],
  ],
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

const MODEL_LABELS = {
  'dossier-demo': 'Offline app guide',
  'claude-sonnet-4-5': 'Claude Sonnet 4.5',
  'claude-haiku-4-5': 'Claude Haiku 4.5',
  'claude-opus-4-1': 'Claude Opus 4.1',
};
function aiModelLabel(provider) {
  const model = String(provider?.model || provider?.defaultModel || '').trim();
  return MODEL_LABELS[model.toLowerCase()] || model || provider?.name || 'Choose model';
}
/**
 * The credential behind the live provider. A provider may hold several named
 * keys; the chat uses the active one, and with more than one key the label says
 * whose key it is so two OpenAI keys are never mistaken for each other.
 */
function activeCredential(providers, activeProvider, activeKeyId) {
  const provider = providers.find((entry) => entry.id === activeProvider) || null;
  const keys = provider?.keys || [];
  const key = keys.find((entry) => entry.id === activeKeyId) || keys[0] || null;
  return { provider, key, keys };
}
function credentialLabel(provider, key) {
  if (!provider) return 'Choose model';
  const keys = provider.keys || [];
  const model = key?.model || provider.model;
  const base = aiModelLabel({ ...provider, model });
  return key && keys.length > 1 ? `${key.name} · ${base}` : base;
}
function aiReplyName(provider) {
  const model = String(provider?.model || provider?.defaultModel || '').toLowerCase();
  return provider?.id === 'anthropic' || model.startsWith('claude-') ? 'Claude' : provider?.name || 'AI';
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
  let activeKey = 'demo';
  let messages = [];
  let proposals = [];
  let streaming = null;
  let sending = false;
  let draft = '';
  let composer = null;
  let composerShell = null;
  let attachRow = null;
  let attachments = [];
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
    activeKey = payload.activeKey || 'demo';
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

  // --- composer: attachments ------------------------------------------
  const MAX_ATTACHMENTS = 4;
  const fileExt = (file) => String(file.name || '').split('.').pop()?.toLowerCase() ?? '';
  const isPdfFile = (file) => file.type === 'application/pdf' || fileExt(file) === 'pdf';
  // Read the head of the file and count control bytes — printable enough means text.
  async function looksLikeText(file) {
    try {
      const head = new Uint8Array(await file.slice(0, 8192).arrayBuffer());
      if (!head.length) return false;
      let control = 0;
      for (const byte of head) {
        const ok = byte === 9 || byte === 10 || byte === 13 || byte >= 32;
        if (!ok) control += 1;
      }
      return control / head.length <= 0.15;
    } catch { return false; }
  }
  function fileToBase64(file) {
    return new Promise((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => { const s = String(reader.result || ''); const comma = s.indexOf(','); resolve(comma >= 0 ? s.slice(comma + 1) : s); };
      reader.onerror = () => reject(new Error(`«${file.name || 'file'}» could not be read`));
      reader.readAsDataURL(file);
    });
  }
  const attachmentSummaryOf = (list) => list.map((entry) => entry.name).join(', ');
  async function handleFiles(list) {
    const incoming = [...(list || [])].filter(Boolean);
    if (!incoming.length) return;
    for (const file of incoming) {
      if (attachments.length >= MAX_ATTACHMENTS) { ctx.toast(`At most ${MAX_ATTACHMENTS} attachments per message`, { tone: 'error' }); break; }
      if (file.type?.startsWith('image/')) {
        try {
          const dataUrl = await downscaleImage(file);
          const comma = dataUrl.indexOf(',');
          attachments.push({ name: file.name || 'image.jpg', kind: 'image', mime: 'image/jpeg', data: dataUrl.slice(comma + 1), preview: dataUrl });
        } catch (error) {
          ctx.toast(error.message || 'That picture could not be processed', { tone: 'error' });
        }
      } else if (isPdfFile(file)) {
        if (file.size > 3 * 1024 * 1024) { ctx.toast(`«${file.name}» is too big — PDFs up to 3 MB can be sent`, { tone: 'error' }); continue; }
        const data = await fileToBase64(file);
        attachments.push({ name: file.name || 'document.pdf', kind: 'pdf', mime: 'application/pdf', data });
      } else {
        if (file.size > 220 * 1024) { ctx.toast(`«${file.name}» is too big for a text attachment (max 220 KB)`, { tone: 'error' }); continue; }
        if (await looksLikeText(file)) {
          const text = await file.text();
          attachments.push({ name: file.name || 'notes.txt', kind: 'text', mime: file.type || 'text/plain', text });
        } else {
          ctx.toast(`«${file.name}» cannot be read as text or PDF — export it first (PDF, CSV, TXT…)`, { tone: 'error' });
        }
      }
    }
    renderAttachRow();
  }
  function renderAttachRow() {
    if (!attachRow) return;
    attachRow.replaceChildren(...attachments.map((entry, index) => el('span', { class: 'b-ai-attach' },
      entry.kind === 'image'
        ? el('img', { class: 'b-ai-attach__thumb', src: entry.preview, alt: entry.name })
        : icon('paperclip', 14, { bare: true }),
      el('span', { class: 'b-ai-attach__name', text: entry.name, title: entry.name }),
      el('button', { class: 'b-ai-attach__remove', type: 'button', 'aria-label': `Remove ${entry.name}`,
        onClick: () => { attachments.splice(index, 1); renderAttachRow(); } }, icon('close', 12, { bare: true, plain: true })))));
    attachRow.hidden = attachments.length === 0;
  }

  // --- composer: short popovers (skill / model) -------------------------
  let openMenu = null;
  let outsideHandler = null;
  function closeMenus() {
    openMenu?.remove();
    openMenu = null;
    if (outsideHandler) { document.removeEventListener('pointerdown', outsideHandler, true); outsideHandler = null; }
    page.querySelectorAll('[aria-expanded="true"]').forEach((node) => node.setAttribute('aria-expanded', 'false'));
  }
  function openMenuPanel(anchor, panel) {
    closeMenus();
    panel.setAttribute('role', 'listbox');
    composerShell.append(panel);
    openMenu = panel;
    anchor?.setAttribute('aria-expanded', 'true');
    outsideHandler = (event) => { if (!panel.contains(event.target) && event.target !== anchor && !anchor?.contains(event.target)) closeMenus(); };
    document.addEventListener('pointerdown', outsideHandler, true);
    panel.addEventListener('keydown', (event) => { if (event.key === 'Escape') { event.stopPropagation(); closeMenus(); anchor?.focus?.(); } });
  }
  function selectSkillById(id) {
    if (sending) { ctx.toast('Wait for the current reply before changing skill'); return; }
    if (id === active) return;
    active = id; ++threadGeneration;
    messages = []; proposals = []; streaming = null; followingBottom = true;
    paint();
    loadThread().catch((error) => { if (!disposed) ctx.toast(error.message, { tone: 'error' }); });
  }
  function skillMenuPanel(anchor) {
    const panel = el('div', { class: 'b-ai-menu b-ai-skill-menu' });
    skills.forEach((entry) => {
      const isActive = entry.id === active;
      panel.append(el('button', {
        class: `b-ai-menu__item${isActive ? ' is-active' : ''}`, type: 'button', role: 'option',
        'aria-selected': String(isActive), onClick: () => { closeMenus(); selectSkillById(entry.id); },
      },
        icon('sparkles', 16, { bare: true }),
        el('span', { class: 'b-ai-menu__text' },
          el('strong', { text: entry.name || entry.id }),
          el('small', { text: entry.tagline || '' })),
        isActive ? el('span', { class: 'b-ai-menu__check', 'aria-hidden': 'true' }, tickSvg(24)) : null));
    });
    panel.append(el('button', {
      class: 'b-ai-menu__item b-ai-menu__item--quiet', type: 'button',
      onClick: () => { closeMenus(); skillSheet(); },
    }, icon('plus', 16, { bare: true }), el('span', { class: 'b-ai-menu__text' }, el('strong', { text: 'New skill…' }))));
    return panel;
  }
  async function activateCredential(id) {
    if (sending) { ctx.toast('Wait for the current reply before changing model'); return; }
    if (id === activeKey) return;
    try {
      await activateKey(id);
      ++providersGeneration;
      await loadProviders();
    } catch (error) {
      ctx.toast(error.message || 'The provider could not be activated', { tone: 'error' });
    }
  }
  // Mirrors the skills popover: the models that are ready to use (demo or a
  // saved key), one tap to switch, and the last row goes to the AI keys page.
  function modelMenuPanel(anchor) {
    const panel = el('div', { class: 'b-ai-menu b-ai-model-menu' });
    // One row per credential: two keys of one provider are two choices.
    const rows = [];
    providers.forEach((entry) => {
      if (entry.keyless) { rows.push({ provider: entry, key: null, id: 'demo', label: aiModelLabel(entry), model: '' }); return; }
      (entry.keys || []).filter((key) => key.hasKey).forEach((key) => {
        rows.push({ provider: entry, key, id: key.id, label: credentialLabel(entry, key), model: String(key.model || entry.model || entry.defaultModel || '').trim() });
      });
    });
    if (!rows.length) panel.append(el('div', { class: 'b-ai-menu__empty', text: 'No model added yet' }));
    rows.forEach((row) => {
      const isActive = row.key ? row.key.id === activeKey : row.provider.id === activeProvider && !rows.some((other) => other.id === activeKey);
      const withName = Boolean(row.key) ? row.label : aiModelLabel(row.provider);
      panel.append(el('button', {
        class: `b-ai-menu__item${isActive ? ' is-active' : ''}`, type: 'button', role: 'option',
        'aria-selected': String(isActive), onClick: () => { closeMenus(); activateCredential(row.id); },
      },
        icon('bolt', 16, { bare: true }),
        el('span', { class: 'b-ai-menu__text' },
          el('strong', { text: withName }),
          el('small', { text: [row.provider.name, row.model && row.model !== withName ? row.model : ''].filter(Boolean).join(' · ') })),
        isActive ? el('span', { class: 'b-ai-menu__check', 'aria-hidden': 'true' }, tickSvg(24)) : null));
    });
    panel.append(el('button', {
      class: 'b-ai-menu__item b-ai-menu__item--quiet', type: 'button',
      onClick: () => { closeMenus(); ctx.go('settings/ai'); },
    }, icon('plus', 16, { bare: true }), el('span', { class: 'b-ai-menu__text' }, el('strong', { text: 'Add a model…' }))));
    return panel;
  }
  function composerRoot() {
    const currentSkill = skills.find((entry) => entry.id === active);
    const { provider, key } = activeCredential(providers, activeProvider, activeKey);
    const model = credentialLabel(provider, key);
    // A lightweight, multiline chat editor instead of the usual textarea chrome.
    // Keep a value/disabled interface for the send and prompt actions below.
    const text = el('div', {
      class: 'b-ai-composer__field', role: 'textbox', 'aria-label': 'Message',
      'aria-multiline': 'true', 'aria-placeholder': `Reply to ${aiReplyName(provider)}…`,
      'data-placeholder': `Reply to ${aiReplyName(provider)}…`,
      contenteditable: 'plaintext-only', dir: 'auto', spellcheck: 'true',
    });
    const maxMessageLength = 4000;
    const readText = () => text.innerText ?? text.textContent ?? '';
    const updateEmpty = () => { text.dataset.empty = String(!readText()); };
    Object.defineProperties(text, {
      value: {
        get: readText,
        set: (value) => { text.textContent = String(value ?? '').slice(0, maxMessageLength); updateEmpty(); },
      },
      disabled: {
        get: () => text.getAttribute('contenteditable') === 'false',
        set: (disabled) => {
          text.setAttribute('contenteditable', disabled ? 'false' : 'plaintext-only');
          text.setAttribute('aria-disabled', String(Boolean(disabled)));
          if (disabled) text.setAttribute('tabindex', '-1'); else text.removeAttribute('tabindex');
        },
      },
    });
    text.value = draft;
    text.addEventListener('input', () => {
      if (text.value.length > maxMessageLength) text.value = text.value.slice(0, maxMessageLength);
      draft = text.value;
      updateEmpty();
    });
    text.addEventListener('keydown', (event) => {
      if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
        event.preventDefault();
        send(text);
      }
    });
    // Paste an image (or several files) straight into the field.
    text.addEventListener('paste', (event) => {
      const clipboard = event.clipboardData;
      if (!clipboard) return;
      const files = [...(clipboard.files || [])];
      for (const item of [...(clipboard.items || [])]) {
        const file = item.kind === 'file' ? item.getAsFile?.() : null;
        if (file && !files.includes(file)) files.push(file);
      }
      if (files.length) { event.preventDefault(); handleFiles(files); return; }
      // Insert plain text only, even in browsers without plaintext-only support.
      const plain = clipboard.getData('text/plain');
      if (!plain) return;
      event.preventDefault();
      const selection = window.getSelection();
      if (!selection) return;
      const hasEditorSelection = selection.rangeCount && text.contains(selection.anchorNode) && text.contains(selection.focusNode);
      const range = hasEditorSelection ? selection.getRangeAt(0) : document.createRange();
      if (!hasEditorSelection) { range.selectNodeContents(text); range.collapse(false); }
      range.deleteContents();
      const node = document.createTextNode(plain);
      range.insertNode(node);
      range.setStartAfter(node);
      range.collapse(true);
      selection.removeAllRanges();
      selection.addRange(range);
      text.dispatchEvent(new window.Event('input', { bubbles: true }));
    });
    const fileInput = el('input', {
      type: 'file', multiple: true, hidden: true, tabindex: '-1', 'aria-hidden': 'true',
      accept: '*/*',
    });
    fileInput.addEventListener('change', () => { handleFiles(fileInput.files); fileInput.value = ''; });
    const addButton = el('button', {
      class: 'b-ai-composer__add', type: 'button', 'aria-label': 'Attach image or file', onClick: () => fileInput.click(),
    }, icon('paperclip', 20, { bare: true }));
    const modelButton = el('button', {
      class: 'b-ai-composer__model', type: 'button', title: 'Choose the AI model',
      'aria-haspopup': 'listbox', 'aria-expanded': 'false',
      onClick: () => { if (openMenu?.classList.contains('b-ai-model-menu')) { closeMenus(); return; } openMenuPanel(modelButton, modelMenuPanel(modelButton)); },
    }, el('span', { text: model }), icon('chevronDown', 16, { bare: true }));
    const skillButton = el('button', {
      class: 'b-ai-composer__skill', type: 'button', 'aria-haspopup': 'listbox', 'aria-expanded': 'false',
      onClick: () => { if (openMenu?.classList.contains('b-ai-skill-menu')) { closeMenus(); return; } openMenuPanel(skillButton, skillMenuPanel(skillButton)); },
    }, icon('sparkles', 14, { bare: true }), el('span', { text: currentSkill?.name || 'Choose a skill' }), icon('chevronDown', 12, { bare: true }));
    const sendButton = el('button', {
      class: 'b-ai-composer__send', type: 'button', 'aria-label': 'Send',
      disabled: sending || !active, onClick: () => send(text),
    }, icon('arrowUp', 20, { bare: true }));
    composer = { input: text, sendButton };
    attachRow = el('div', { class: 'b-ai-attach-row', hidden: true });
    composerShell = el('div', { class: 'b-ai-composer' },
      el('div', { class: 'b-ai-composer__meta' },
        skillButton,
        el('span', { class: 'b-ai-composer__dot', 'aria-hidden': 'true' }),
        el('span', { class: 'b-ai-composer__tagline', text: currentSkill?.tagline || 'Select a skill to start a conversation.' })),
      text,
      attachRow,
      el('div', { class: 'b-ai-composer__actions' }, addButton, modelButton, sendButton),
      fileInput);
    renderAttachRow();
    return composerShell;
  }

  function paint() {
    if (disposed) return;
    if (ctx.headerActions) {
      render(ctx.headerActions, circleBtn('sliders', { size: 'sm', variant: 'plain', label: 'AI tools', onClick: toolsSheet }));
    }
    renderWorkspace(page, 'ai',
      // The handset keeps its own heading button; desktop uses the header slot.
      region('heading', el('div', { class: 'b-ai-heading-actions' },
        circleBtn('sliders', { size: 'sm', variant: 'plain', label: 'AI tools', onClick: toolsSheet }))),
      region('provider', providerDetails),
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
    const { provider, key, keys } = activeCredential(providers, activeProvider, activeKey);
    render(providerDetails,
      tile({ tone: 'lime', art: 'bc', pad: 'lg' }, label('Provider · next reply'),
        flower({ glyphIcon: 'sparkles', color: 'var(--on-accent)', size: 38 }),
        el('h2', { text: provider?.name || activeProvider }),
        keys.length > 1 && key ? mono(key.name) : null,
        mono(key?.model || provider?.model || provider?.defaultModel || 'Phone default model'),
        chip(key ? `Active key · ${key.name}` : provider?.keyless ? 'No key required' : provider?.hasKey ? 'Key saved on phone' : 'Key not configured', { sm: true }),
        btn('AI provider settings', { sm: true, variant: 'ghost', onClick: () => ctx.go('settings/ai') })),
      tile({ tone: 'navy', art: 'ab', pad: 'lg' }, label('Keys stay on your phone'),
        hint('Provider changes affect the next reply, not old messages. Saved keys alone do not activate a provider. Model output still needs independent verification.')));
  }
  function turnPhase() {
    if (!streaming) return null;
    if (streaming.tool) return 'tool';
    if (readableStream(streaming.text)) return 'responding';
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
      + '<g transform="translate(42 33.2) scale(1.5)"><g class="b-ai-bolt"><path d="M13 3 6 13h5l-1 8 8-11h-5z" fill="#c8f43c"/></g></g>'
      + '<g transform="translate(58.9 37.8) scale(1.12)"><g class="b-ai-bolt b-ai-bolt--2"><path d="M13 3 6 13h5l-1 8 8-11h-5z" fill="#b9a9ff"/></g></g>'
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
    const answerNode = el('div', { class: 'b-ai-deck__answer-text md' }, markdown(readableStream(streaming?.text) || 'Preparing the next step…'));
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
      render(deckLive.answerText, markdown(readableStream(streaming.text) || 'Preparing the next step…'));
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
        btn('Save as alert', { sm: true, disabled: !proposal.pair || !Number.isFinite(Number(proposal.level)) || Number(proposal.level) <= 0, onClick: async (event) => {
          const button = event.currentTarget; button.disabled = true;
          const answer = await report(ctx, () => saveAlert({
            pair: proposal.pair, target: proposal.level,
            note: proposal.note || `Proposed by the ${active} skill`,
            channel: proposal.channel || 'Phone', direction: proposal.direction,
          }), 'Alert armed on the phone');
          if (answer.ok) { proposals = proposals.filter(p => p.id !== proposal.id); paintThread(); }
          else button.disabled = false;
        } }),
        btn('Dismiss', { sm: true, variant: 'quiet', onClick: () => { proposals = proposals.filter(p => p.id !== proposal.id); paintThread(); } })));
  }
  function paintThread() {
    resetDeck();
    const shouldFollow = followingBottom;
    const previousTop = threadRoot.scrollTop;
    const visibleMessages = messages.filter((message) => String(message.role).toLowerCase() !== 'tool');
    const bubbleOf = (message) => el('div', { class: 'b-ai-bubble' },
      message.role === 'user' ? el('p', { class: 'b-dossier-prose', text: message.content || '' }) : reportContent(message.content));
    const nodes = visibleMessages.map((message, index) => el('article', {
      class: `b-ai-message b-ai-message--${message.role === 'user' ? 'user' : 'assistant'}${index === visibleMessages.length - 1 ? ' is-latest' : ''}`,
    },
      el('div', { class: 'b-ai-message-meta b-row b-row--between' },
        el('div', { class: 'b-row' }, message.role === 'user' ? null : appIcon(28),
          mono(message.role === 'user' ? 'You' : 'Yildirim AI')),
        mono(messageTime(message.time))),
      bubbleOf(message)));
    if (streaming) { const deck = deckForStreaming(); if (deck) nodes.push(deck); }
    if (!visibleMessages.length && !streaming && !proposals.length) {
      const prompts = promptsForSkill(skills.find((entry) => entry.id === active));
      nodes.push(el('section', { class: 'b-ai-welcome' },
        label(`${skills.find((entry) => entry.id === active)?.name || 'AI'} · READY`),
        el('h1', {}, 'What should ', el('em', { text: skills.find((entry) => entry.id === active)?.name || 'the market' }), ' explore?'),
        hint(activeProvider === 'demo'
          ? 'Ask about app features. Local topic-based help needs no key or external AI connection. Select an online provider for general AI.'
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
    if ((!message && !attachments.length) || !active || sending) return;
    const activeCat = providers.find((entry) => entry.id === activeProvider);
    const activeModel = String(activeCat?.model || activeCat?.defaultModel || '').toLowerCase();
    const activeKind = String(activeCat?.kind || '').toLowerCase();
    const visionHint = ['gpt-4o', 'gpt-4.1', 'o3', 'o4-mini', 'vision', '-vl', 'vl-', 'vl:', 'pixtral', 'llava', 'claude', 'gemini', 'qwen2.5-vl', 'qwen2-vl', 'deepseek-vl', 'grok-2-vision', 'llama-3.2'];
    const canSeeImages = activeKind !== 'demo'
      && (visionHint.some((hint) => activeModel.includes(hint))
        || ['anthropic', 'google', 'openai', 'mistral'].includes(activeKind));
    if (attachments.some((entry) => entry.kind === 'image') && !canSeeImages) {
      ctx.toast('مدل فعال تصویر نمی‌بیند. یک مدل دارای بینایی (vision) را در تنظیمات → AI فعال کنید.', { tone: 'error' });
      return;
    }
    if (attachments.some((entry) => entry.kind === 'pdf') && !['anthropic', 'google'].includes(activeKind)) {
      ctx.toast('ارائه‌دهنده فعال فایل PDF نمی‌پذیرد — متن/فایل متنی بفرستید یا Claude / Gemini را فعال کنید.', { tone: 'error' });
      return;
    }
    const skillId = active;
    const staged = attachments;
    attachments = [];
    renderAttachRow();
    ++threadGeneration; // An older thread read must not erase the new turn.
    sending = true;
    followingBottom = true;
    draft = '';
    const marker = staged.length ? `\n📎 ${attachmentSummaryOf(staged)}` : '';
    messages = [...messages, { role: 'user', content: (message + marker).trim(), time: Date.now() }];
    streaming = { runId: '', skillId: active, text: '', tool: '', tools: [] };
    if (textNode) textNode.value = '';
    if (composer) { composer.sendButton.disabled = true; composer.input.disabled = true; }
    paintThread();
    try {
      const result = await postChat({ skillId, message, ...(staged.length ? { attachments: staged.map((entry) => entry.kind === 'image'
        ? { name: entry.name, kind: 'image', mime: entry.mime, data: entry.data }
        : entry.kind === 'pdf'
          ? { name: entry.name, kind: 'pdf', mime: 'application/pdf', data: entry.data }
          : { name: entry.name, kind: 'text', mime: entry.mime, text: entry.text }) } : {}) });
      if (disposed || active !== skillId) return;
      streaming = null;
      messages = result.messages || messages;
      proposals = [...new Map([...proposals, ...(result.proposals || [])].map(p => [p.id, p])).values()];
      if (result.error) ctx.toast(result.error, { tone: 'error' });
    } catch (error) {
      if (!disposed && active === skillId) {
        streaming = null;
        attachments = staged;
        renderAttachRow();
        ctx.toast(error.message, { tone: 'error' });
      }
    } finally {
      sending = false;
      if (textNode) textNode.value = '';
      if (!disposed) paint();
    }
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
    const { provider, key } = activeCredential(providers, activeProvider, activeKey);
    openSheet({ eyebrow: 'AI console', title: 'AI tools', body: el('div', { class: 'b-stack b-ai-tools' },
      el('section', { class: 'b-ai-tools__provider' },
        label('Provider'),
        el('strong', { text: provider?.name || activeProvider }),
        mono(key?.model || provider?.model || provider?.defaultModel || 'Offline app guide'),
        btn('Provider settings', { wide: true, variant: 'ghost', icon: 'sliders', onClick: () => { ctx.closeSheet(); ctx.go('settings/ai'); } })),
      el('section', { class: 'b-ai-tools__history' }, label('History'),
        btn('Export history', { wide: true, variant: 'ghost', icon: 'download', onClick: exportHistory }),
        btn('Delete all history', { wide: true, variant: 'quiet', icon: 'trash', onClick: wipeHistory }))) });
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
    ctx.on('ai.proposal', (data) => { if (data?.proposal && (!data.skillId || data.skillId === active)) { if (!proposals.some(p => p.id === data.proposal.id)) proposals.push(data.proposal); paintThread(); } }),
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
    ctx.headerActions?.replaceChildren();
    closeMenus();
    off.forEach((dispose) => dispose());
  } };
}
