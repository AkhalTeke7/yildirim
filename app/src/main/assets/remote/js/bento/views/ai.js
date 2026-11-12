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
  clearMessages, exportAi, saveSkill, deleteSkill, saveProvider,
  activateProvider, testProvider, removeProvider, saveAlert,
} from '../actions.js';
import {
  btn, chip, circleBtn, el, hint, input, label, mono, openSheet, render,
  select, textarea, tile, titleRow, toggle,
} from '../kit.js';

const STARTERS = [
  'Gold / USD — read the current structure',
  'Where is momentum shifting on NASDAQ / US?',
  'Map the key levels on BTC / USD for the week',
];

export default async function aiView(ctx) {
  const page = el('div', { class: 'b-stack' });
  const threadRoot = el('div', { class: 'b-stack' });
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

  async function loadSkills() {
    const payload = await getSkills();
    skills = payload.skills || [];
    if (!active || !skills.some((skill) => skill.id === active)) active = skills[0]?.id || null;
    paint();
  }
  async function loadProviders() {
    const payload = await getProviders();
    providers = payload.providers || [];
    activeProvider = payload.active || 'demo';
    paint();
  }
  async function loadThread() {
    if (!active) { messages = []; paint(); return; }
    const payload = await getThread(active);
    if (disposed) return;
    messages = payload.messages || [];
    proposals = [];
    paint();
  }

  function skillCard(entry) {
    const builtin = Boolean(entry.builtin || entry.builtIn);
    return tile({ wide: true, pad: 'sm' },
      chip(entry.name || entry.id, { active: entry.id === active, onClick: () => {
        active = entry.id;
        paint();
        loadThread().catch((error) => ctx.toast(error.message, { tone: 'error' }));
      } }),
      builtin ? mono('CORE') : btn('Delete', { sm: true, variant: 'quiet', onClick: async () => {
        const answer = await report(ctx, () => deleteSkill(entry.id), 'Skill deleted');
        if (answer.ok) {
          if (active === entry.id) active = null;
          await Promise.all([loadSkills(), loadThread()]);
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
    return el('div', { class: 'b-stack' }, ...starters, text, sendButton);
  }

  function paint() {
    if (disposed) return;
    const skill = skills.find((entry) => entry.id === active);
    const provider = providers.find((entry) => entry.id === activeProvider);
    const skillCards = skills.length ? skills.map(skillCard) : [hint('No skills on this phone.')];
    render(page,
      titleRow('AI console', { right: circleBtn('sliders', { size: 'sm', variant: 'plain', label: 'Provider keys', onClick: providerSheet }) }),
      tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
        label(skill?.name || 'No skill selected'),
        el('span', { class: 'b-tile__value b-tile__value--md', text: skill?.tagline || 'Dossier Mode' }),
        hint(`${provider?.name || activeProvider} · ${provider?.model || provider?.defaultModel || 'default model'} · keys stay on the phone`),
        el('div', { class: 'b-row b-row--wrap', style: { marginTop: '12px' } },
          btn('New skill', { sm: true, variant: 'ghost', onClick: skillSheet }),
          btn('New chat', { sm: true, variant: 'quiet', onClick: newChat }),
          btn('Export', { sm: true, variant: 'quiet', onClick: exportHistory }),
          btn('Wipe', { sm: true, variant: 'quiet', onClick: wipeHistory }))),
      tile({ wide: true, pad: 'lg' }, label('Skills'), ...skillCards),
      tile({ wide: true, pad: 'lg' }, label('Conversation'), threadRoot, proposalRoot, composerRoot()));
    paintThread();
  }

  function paintThread() {
    const nodes = messages.map((message) => tile({ tone: message.role === 'user' ? 'violet' : '', wide: true, pad: 'lg' },
      el('div', { class: 'b-row b-row--between' }, mono(message.role || 'assistant'),
        mono(new Date(message.time || Date.now()).toLocaleString())),
      el('div', { style: { whiteSpace: 'pre-wrap', marginTop: '8px', lineHeight: '1.6' } }, markdown(message.content || ''))));
    if (streaming) {
      nodes.push(tile({ tone: 'teal', wide: true, pad: 'lg' },
        label('Streaming'),
        (streaming.tools || []).length ? mono(`tools · ${streaming.tools.join(', ')}`) : null,
        el('div', { style: { whiteSpace: 'pre-wrap', marginTop: '8px', lineHeight: '1.6' } }, markdown(streaming.text || '…'))));
    }
    render(threadRoot, ...(nodes.length ? nodes : [hint('Ask anything. The answer streams in from the phone.')]));
    paintProposals();
  }

  function paintProposals() {
    render(proposalRoot, ...proposals.map((proposal, index) => tile({ tone: 'plum', wide: true, pad: 'lg' },
      label('Proposed alert'), mono(`${proposal.pair || ''} ${proposal.direction || 'level'} ${proposal.level || ''}`),
      hint(proposal.note || ''),
      el('div', { class: 'b-row b-row--wrap' },
        btn('Save as alert', { sm: true, onClick: async () => {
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
    sending = true;
    draft = '';
    messages = [...messages, { role: 'user', content: message, time: Date.now() }];
    streaming = { runId: '', skillId: active, text: '', tools: [] };
    paintThread();
    try {
      const result = await postChat({ skillId: active, message });
      streaming = null;
      messages = result.messages || messages;
      proposals = [...proposals, ...(result.proposals || [])];
      if (result.error) ctx.toast(result.error, { tone: 'error' });
    } catch (error) {
      streaming = null;
      ctx.toast(error.message, { tone: 'error' });
    } finally {
      sending = false;
      if (textNode) textNode.value = '';
      paint();
    }
  }

  async function newChat() {
    if (sending || !active) return;
    if (messages.length && !window.confirm('Clear this skill’s thread and start a new chat?')) return;
    const answer = await report(ctx, () => clearThread(active), 'Thread cleared');
    if (answer.ok) { messages = []; proposals = []; paint(); }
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
    const answer = await report(ctx, clearMessages, 'History + cache cleared');
    if (answer.ok) { messages = []; proposals = []; streaming = null; draft = ''; paint(); }
  }

  function skillSheet() {
    const draftSkill = { name: '', tagline: '', rune: '𐰀', systemPrompt: '' };
    const name = input({ label: 'Name', onInput: (value) => { draftSkill.name = value; } });
    const tagline = input({ label: 'Tagline', onInput: (value) => { draftSkill.tagline = value; } });
    const rune = input({ value: draftSkill.rune, label: 'Rune', onInput: (value) => { draftSkill.rune = value; } });
    const prompt = textarea({ label: 'System prompt', placeholder: 'What this skill is for…',
      onInput: (value) => { draftSkill.systemPrompt = value; } });
    openSheet({ eyebrow: 'AI console', title: 'Custom skill', body: el('div', { class: 'b-stack' },
      tile({ wide: true, pad: 'lg' }, label('Name'), name, label('Tagline'), tagline, label('Rune'), rune,
        label('System prompt'), prompt),
      btn('Create', { icon: 'check', wide: true, onClick: async () => {
        if (!draftSkill.name.trim() || !draftSkill.systemPrompt.trim()) {
          ctx.toast('A name and a system prompt are required', { tone: 'error' });
          return;
        }
        const answer = await report(ctx, () => saveSkill(draftSkill), 'Skill stored on the phone');
        if (answer.ok) { ctx.closeSheet(); await loadSkills(); }
      } })) });
  }

  function providerSheet() {
    const sheetUi = openSheet({ eyebrow: 'AI console', title: 'Provider keys', body: el('div', { class: 'b-stack' }) });
    const root = sheetUi.body.firstElementChild;
    function repaint() {
      const cards = providers.map((provider) => {
        const keyInput = input({ type: 'password', value: '', label: `${provider.name} key`,
          placeholder: provider.keyless ? 'not needed for this provider' : 'paste a key — or type clear to remove it' });
        let modelValue = provider.model || provider.defaultModel || '';
        const modelChoices = [...new Set([modelValue, ...(provider.models || [])].filter(Boolean))];
        const modelField = modelChoices.length
          ? select(modelChoices.map((model) => ({ id: model, label: model })), modelValue,
            (value) => { modelValue = value; })
          : input({ value: modelValue, label: `${provider.name} model`, onInput: (value) => { modelValue = value; } });
        const baseInput = input({ value: provider.customBaseUrl || provider.baseUrl || '', label: `${provider.name} base URL` });
        let makeActive = provider.active === true;
        const activeToggle = toggle(makeActive, (value) => { makeActive = value; });
        const saveDraft = (activate) => saveProvider({
          id: provider.id, apiKey: keyInput.value, model: modelValue,
          baseUrl: baseInput.value, makeActive: activate,
        });
        const actions = [
          btn('Save', { sm: true, onClick: async () => {
            const answer = await report(ctx, () => saveDraft(makeActive), 'Provider saved');
            if (answer.ok) { await loadProviders(); repaint(); }
          } }),
          btn('Activate', { sm: true, variant: 'ghost', onClick: async () => {
            const answer = await report(ctx, () => activateProvider(provider.id), 'Active provider changed');
            if (answer.ok) { await loadProviders(); repaint(); }
          } }),
          btn('Test', { sm: true, variant: 'ghost', onClick: async () => {
            // A newly pasted key has to be stored before the phone can test it;
            // the masked value the API echoes back is never written again.
            if (keyInput.value && !keyInput.value.includes('\u2022')) {
              const saved = await report(ctx, () => saveDraft(false), 'Key stored');
              if (!saved.ok) return;
            }
            await report(ctx, () => testProvider(provider.id), 'Key tested');
          } }),
        ];
        if (provider.saved) actions.push(btn('Remove', { sm: true, variant: 'quiet', onClick: async () => {
          const answer = await report(ctx, () => removeProvider(provider.id), 'Provider removed');
          if (answer.ok) { await loadProviders(); repaint(); }
        } }));
        return tile({ wide: true, pad: 'lg' },
          el('div', { class: 'b-row b-row--between' },
            el('strong', { class: 'b-tile__value b-tile__value--md', text: provider.name || provider.id }),
            chip(provider.id === activeProvider ? 'ACTIVE' : provider.hasKey ? 'SAVED' : 'EMPTY',
              { sm: true, active: provider.id === activeProvider })),
          hint(provider.hint || ''),
          provider.hasKey ? mono(`stored key ${provider.apiKey}`) : mono('no key stored yet'),
          label('API key — blank keeps the stored value, “clear” removes it'), keyInput,
          label('Model'), modelField,
          label('Base URL'), baseInput,
          el('div', { class: 'b-row b-row--wrap' }, activeToggle, mono('make this the active provider')),
          el('div', { class: 'b-row b-row--wrap' }, ...actions));
      });
      render(root, titleRow('Provider keys'), ...cards);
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
      paintThread();
    }),
    ctx.on('ai.proposal', (data) => { if (data?.proposal) { proposals.push(data.proposal); paintProposals(); } }),
    ctx.on('messages.changed', (data) => {
      if (!data || data.skillId !== active) return;
      messages = data.messages || messages;
      paintThread();
    }),
    ctx.on('skills.changed', () => loadSkills().catch(() => {})),
    ctx.on('settings.changed', (data) => { if (data?.activeProvider) { activeProvider = data.activeProvider; paint(); } }),
  ];
  return { node: page, dispose: () => { disposed = true; off.forEach((dispose) => dispose()); } };
}
