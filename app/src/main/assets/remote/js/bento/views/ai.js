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
  appIcon, btn, chip, circleBtn, el, hint, input, label, mono, openSheet, render,
  svgEl, textarea, tile, titleRow, flower,
} from '../kit.js';

const STARTERS = [
  'Gold / USD — read the current structure',
  'Where is momentum shifting on NASDAQ / US?',
  'Map the key levels on BTC / USD for the week',
];

// The seven core skills keep recognisable motifs and colours. Custom skills
// receive a stable motif rather than all falling back to the same decoration.
const CORE_SKILL_ART = { 'daily-brief': 0, 'global-macro': 1, 'market-analyst': 2,
  'alert-architect': 3, 'journal-coach': 4, 'macro-news': 5, 'order-blocks': 6 };
const SKILL_GLYPHS = { 'daily-brief': 'sun', 'global-macro': 'globe', 'market-analyst': 'candles',
  'alert-architect': 'bell', 'journal-coach': 'journal', 'macro-news': 'news', 'order-blocks': 'grid' };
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
  const proposalRoot = el('div', { class: 'b-stack' });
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
  let usedTools = [];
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
      messages = []; proposals = []; streaming = null; usedTools = [];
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
    const voices = [['var(--olive)', 'var(--on-olive)'], ['var(--navy)', 'var(--on-navy)'],
      ['var(--teal)', 'var(--on-teal)'], ['var(--plum)', 'var(--on-plum)'],
      ['var(--violet)', 'var(--on-violet)'], ['var(--rust)', 'var(--on-rust)'], ['var(--olive)', 'var(--on-olive)']];
    const [background, foreground] = entry.id === active ? ['var(--accent)', 'var(--on-accent)'] : voices[pattern];
    const name = entry.name || entry.id;
    return tile({ wide: true, pad: 'sm', class: `b-ai-skill${entry.id === active ? ' is-active' : ''}`,
      style: { background, color: foreground }, attrs: { 'data-skill': entry.id } },
      skillArt(pattern),
      el('button', { class: 'b-ai-skill__select', type: 'button', 'aria-label': name,
        'aria-pressed': String(entry.id === active), onClick: () => {
          if (sending) { ctx.toast('Wait for the current reply before changing skill'); return; }
          if (active === entry.id) return;
          active = entry.id; ++threadGeneration;
          messages = []; proposals = []; streaming = null; usedTools = [];
          paint();
          loadThread().catch((error) => { if (!disposed) ctx.toast(error.message, { tone: 'error' }); });
        } },
        el('span', { class: 'b-ai-skill-flower' }, flower({ glyphIcon: SKILL_GLYPHS[entry.id] || 'sparkles', color: foreground, glyphColor: background, size: 32, glyphScale: 1.9 })),
        el('span', { class: 'b-ai-skill__text' }, el('strong', { text: name }), mono(builtin ? 'CORE' : 'CUSTOM'))),
      builtin ? null : btn('Delete', { class: 'b-ai-skill__delete', sm: true, variant: 'quiet', ariaLabel: `Delete ${name}`, onClick: async () => {
        if (sending) { ctx.toast('Wait for the current reply before deleting a skill'); return; }
        const answer = await report(ctx, () => deleteSkill(entry.id), 'Skill deleted');
        if (answer.ok && !disposed) {
          if (active === entry.id) {
            active = null; ++threadGeneration;
            messages = []; proposals = []; streaming = null; usedTools = [];
            paint();
          }
          await loadSkills();
          await loadThread();
        }
      } }));
  }

  function composerRoot() {
    const text = textarea({ value: draft, label: 'Message', placeholder: 'Ask the model…' });
    text.style.minHeight = '84px';
    text.addEventListener('input', () => { draft = text.value; });
    text.addEventListener('keydown', (event) => {
      if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
        event.preventDefault();
        send(text);
      }
    });
    const sendButton = btn('Send', { icon: 'send', disabled: sending || !active, onClick: () => send(text) });
    composer = { input: text, sendButton };
    const starters = messages.length ? [] : STARTERS.map((prompt) => tile({ wide: true, pad: 'sm', click: () => {
      draft = prompt;
      text.value = prompt;
      text.focus();
    } }, hint(prompt)));
    return el('div', { class: 'b-stack b-ai-composer' }, ...starters, text, sendButton);
  }

  function paint() {
    if (disposed) return;
    const skill = skills.find((entry) => entry.id === active);
    const provider = providers.find((entry) => entry.id === activeProvider);
    const skillCards = skills.length ? skills.map(skillCard) : [hint('No skills on this phone.')];
    renderWorkspace(page, 'ai',
      region('heading', titleRow('AI console', { right: circleBtn('sliders', { size: 'sm', variant: 'plain', label: 'AI tools', onClick: toolsSheet }) })),
      region('provider', providerDetails, tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
        label(skill?.name || 'No skill selected'),
        el('span', { class: 'b-tile__value b-tile__value--md', text: skill?.tagline || 'Dossier Mode' }),
        hint(`${activeProvider === 'demo' ? 'OFFLINE DEMO · ' : 'Active provider · '}${provider?.name || activeProvider} · ${provider?.model || provider?.defaultModel || 'default model'} · keys stay on the phone`),
        el('div', { class: 'b-row b-row--wrap', style: { marginTop: '12px' } },
          btn('New skill', { sm: true, variant: 'ghost', onClick: skillSheet }),
          btn('New chat', { sm: true, variant: 'quiet', onClick: newChat }),
          btn('Export', { sm: true, variant: 'quiet', onClick: exportHistory }),
          btn('Wipe', { sm: true, variant: 'quiet', onClick: wipeHistory })))),
      region('skills', tile({ wide: true, pad: 'lg' }, label('Skills'), ...skillCards)),
      region('conversation', tile({ wide: true, pad: 'lg' },
        el('div', { class: 'b-desktop-only b-ai-conversation-head' },
          flower({ glyphIcon: SKILL_GLYPHS[active] || 'sparkles', color: 'var(--on-violet)', glyphColor: 'var(--violet)', size: 40, glyphScale: 1.8 }),
          el('div', { class: 'b-ai-conversation-head__identity' }, label('Skill'), el('strong', { text: skill?.name || 'Conversation' })),
          chip(provider?.name || activeProvider, { sm: true, onClick: providerSheet }),
          btn('New chat', { sm: true, onClick: newChat })),
        label('Conversation'), threadRoot, proposalRoot, composerRoot())));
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
      tile({ pad: 'lg' }, label('This turn · tools'),
        usedTools.length ? el('div', { class: 'b-stack' }, ...usedTools.map((tool) => mono(`✓ ${tool}`))) : hint('No tool calls reported for this turn.'),
        hint(sending ? 'Streaming from the phone…' : 'Ready for your next question')),
      tile({ tone: 'navy', art: 'ab', pad: 'lg' }, label('Keys stay server-side'),
        hint('Provider changes affect the next reply, not old messages. Saved keys alone do not activate a provider. Model output still needs independent verification.')));
  }
  function paintThread() {
    const follow = threadRoot.scrollHeight - threadRoot.clientHeight - threadRoot.scrollTop < 80;
    const nodes = messages.map((message) => el('article', { class: `b-ai-message b-ai-message--${message.role === 'user' ? 'user' : 'assistant'}` },
      el('div', { class: 'b-ai-message-meta b-row b-row--between' },
        el('div', { class: 'b-row' }, message.role === 'user' ? flower({ glyphIcon: 'sparkles', color: 'var(--accent)', size: 24 }) : appIcon(28),
          mono(message.role === 'user' ? 'You' : message.role === 'tool' ? 'Tool result' : 'Yildirim AI')),
        mono(messageTime(message.time))),
      message.role === 'user' ? el('p', { class: 'b-dossier-prose', text: message.content || '' }) : reportContent(message.content)));
    if (streaming) nodes.push(el('article', { class: 'b-ai-message b-ai-message--streaming', role: 'status' },
      label('Streaming · phone response'), reportContent(streaming.text || 'Waiting for the provider…')));
    render(threadRoot, ...(nodes.length ? nodes : [tile({ tone: 'violet', art: 'ab', pad: 'lg' },
      appIcon(44), titleRow('Ask the market'),
      hint(activeProvider === 'demo' ? 'Demo is an offline example, not a live model. Choose and activate a provider to use live AI.' : 'Choose a skill and ask a question. Replies stream from the provider through your phone.'))]));
    if (follow) requestAnimationFrame(() => { if (!disposed) threadRoot.scrollTop = threadRoot.scrollHeight; });
    paintProposals();
    paintProviderDetails();
  }

  function paintProposals() {
    render(proposalRoot, ...proposals.map((proposal, index) => tile({ tone: 'plum', wide: true, pad: 'lg' },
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
          if (answer.ok) { proposals.splice(index, 1); paintProposals(); }
        } }),
        btn('Dismiss', { sm: true, variant: 'quiet', onClick: () => { proposals.splice(index, 1); paintProposals(); } })))));
  }

  async function send(textNode) {
    const message = (textNode?.value || draft || '').trim();
    if (!message || !active || sending) return;
    const skillId = active;
    ++threadGeneration; // An older thread read must not erase the new turn.
    sending = true;
    usedTools = [];
    draft = '';
    messages = [...messages, { role: 'user', content: message, time: Date.now() }];
    streaming = { runId: '', skillId: active, text: '', tools: [] };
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
    if (answer.ok && !disposed && active === skillId) { messages = []; proposals = []; paint(); }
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
    if (answer.ok && !disposed) { messages = []; proposals = []; streaming = null; draft = ''; paint(); }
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
      tile({ pad: 'lg' }, label('This turn · tools'),
        usedTools.length ? el('div', { class: 'b-stack' }, ...usedTools.map((tool) => mono(`✓ ${tool}`))) : hint('No tool calls reported for this turn.'),
        hint(sending ? 'Streaming from the phone…' : 'Ready for your next question')),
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
        btn('Configure', { sm: true, onClick: () => { ctx.closeSheet(); openProvider(ctx, provider, loadProviders); } }),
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
      streaming = streaming || { runId: data.runId, skillId: data.skillId, text: '', tools: [] };
      streaming.text += data.text || '';
      paintThread();
    }),
    ctx.on('ai.round', (data) => {
      if (!data || data.skillId !== active) return;
      streaming = { runId: data.runId, skillId: data.skillId, text: '', tools: streaming?.tools || [] };
      paintThread();
    }),
    ctx.on('ai.tool', (data) => {
      if (!data || data.skillId !== active) return;
      streaming = streaming || { runId: data.runId, skillId: data.skillId, text: '', tools: [] };
      streaming.tools = [...streaming.tools, data.tool].filter(Boolean);
      usedTools = [...new Set([...usedTools, data.tool].filter(Boolean))];
      paintThread();
    }),
    ctx.on('ai.proposal', (data) => { if (data?.proposal && (!data.skillId || data.skillId === active)) { proposals.push(data.proposal); paintProposals(); } }),
    ctx.on('messages.changed', (data) => {
      if (!data || data.skillId !== active || !Array.isArray(data.messages)) return;
      ++threadGeneration; // The socket is newer than any outstanding GET.
      messages = data.messages;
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
