/**
 * AI — the six built-in skills, custom skills, the streaming console and the
 * provider vault.
 *
 * A turn runs on the phone: `POST /api/ai/chat` drives the same `AiChatRunner`
 * the AI screen uses, including its three-round tool budget and the `draft_alert`
 * rule — the model may *propose* an alert, but saving one is a human click here.
 * Streamed chunks arrive over the WebSocket while the request is in flight, and
 * the finished turn is written to `ai_messages`, so the conversation shows up in
 * the app's thread too.
 */

import { api } from '../api.js';
import { createProviderPanel } from '../providers.js';
import { markdown } from '../markdown.js';
import {
  button, card, chip, el, field, fmt, iconButton, modal, mono, pill, render, sectionLabel, state, stickToBottom, toast,
} from '../ui.js';

export default async function aiView(ctx, container, feature, params = {}) {
  const off = [];
  const dialogs = new Set();
  function openDialog(options) {
    const dialog = modal({ ...options, onClose: () => { dialogs.delete(dialog); options.onClose?.(); } });
    dialogs.add(dialog);
    return dialog;
  }
  container.classList.add('view--ai');

  let skills = [];
  let providers = [];
  let activeProvider = 'demo';
  let activeSkill = null;
  let messages = [];
  let streaming = null; // { runId, skillId, text, tools }
  let proposals = [];
  let sending = false;
  let composerInput = null;
  let draft = '';
  function fillPrompt(value) {
    draft = value;
    if (composerInput) { composerInput.input.value = value; composerInput.input.dispatchEvent(new window.Event('input')); composerInput.input.focus(); }
  }

  const skillRoot = el('div', { class: 'ai-skill-list' });
  const threadRoot = el('div', { class: 'ai-thread' });
  const composerRoot = el('div', { class: 'ai-composer-dock' });
  const proposalRoot = el('div', { class: 'stack' });
  const providerRoot = el('div', { class: 'stack' });
  const statusLine = el('div', { class: 'row', style: { gap: '8px' } });
  const providerPanel = createProviderPanel(providerRoot, (payload) => {
    providers = payload.providers || [];
    activeProvider = payload.active || 'demo';
    renderStatus();
  });

  render(container,
    el('div', { class: 'row row--wrap' }, sectionLabel('𐰇', 'AI Console · Dossier Mode'), el('span', { class: 'grow' }), button('Settings', { variant: 'ghost', onClick: () => openDialog({ title: 'Provider keys', body: providerRoot }) })),
    el('div', { class: 'ai-main remote-ai' },
      el('section', { class: 'ai-rail' }, skillRoot, button('New chat', { title: 'New chat', icon: 'copy', variant: 'quiet', onClick: () => { if (messages.length && !window.confirm('Clear this skill’s thread and start a new chat?')) return; clearThread(); } }), newSkillButton()),
      el('div', { class: 'ai-right' },
        el('section', { class: 'ai-stage' },
          el('div', { class: 'ai-bg', 'aria-hidden': 'true' }, el('div', { class: 'ai-orb ai-orb-a' }), el('div', { class: 'ai-orb ai-orb-b' }), el('div', { class: 'ai-grid' }), el('div', { class: 'ai-vignette' })), threadRoot),
        proposalRoot, composerRoot)));

  async function loadSkills() {
    try {
      const payload = await api.get('/api/ai/skills');
      skills = payload.skills || [];
      if (!activeSkill) activeSkill = skills[0]?.id || null;
      renderSkills();
    } catch (error) {
      render(skillRoot, state({ title: 'Could not load skills', text: error.message, tone: 'error' }));
    }
  }

  async function loadProviders() { await providerPanel.reload(); }

  async function loadThread() {
    if (!activeSkill) return;
    render(threadRoot, state({ title: 'Loading the thread', spin: true }));
    try {
      const payload = await api.get(`/api/ai/threads/${encodeURIComponent(activeSkill)}`);
      messages = payload.messages || [];
      proposals = [];
      renderThread();
      renderProposals();
    } catch (error) {
      render(threadRoot, state({ title: 'Could not load the thread', text: error.message, tone: 'error' }));
    }
  }

  // ------------------------------------------------------------------ skills

  function renderSkills() {
    render(skillRoot,
      skills.map((skill) => el('button', {
        class: ['ai-skill', skill.id === activeSkill ? 'active' : ''].join(' '),
        type: 'button',
        'aria-current': skill.id === activeSkill ? 'page' : null,
        onClick: () => {
          activeSkill = skill.id;
          renderSkills();
          loadThread();
        },
      },
      el('span', { class: 'ai-skill-glyph', text: skill.rune || '𐰀' }),
      el('span', { class: 'grow' },
        el('div', { class: 'ai-skill-name', text: skill.name }),
        el('div', { class: 'hint hint--dim', text: skill.tagline || '' })),
      skill.builtin ? mono('built-in') : el('span', { class: 'row', style: { gap: '4px' } },
        mono('custom'),
        iconButton('trash', { title: `Delete ${skill.name}`, danger: true, onClick: (event) => { event.stopPropagation(); deleteSkill(skill); } })))),
      el('div', { class: 'hint hint--dim' },
        'Built-in skills are part of the app; custom ones are stored in Room on the phone and appear in the AI screen as well.'));
  }

  function newSkillButton() {
    return button('New skill', {
      title: 'New skill',
      variant: 'ghost',
      icon: 'plus',
      onClick: () => {
        const draft = { name: '', tagline: '', rune: '𐰀', systemPrompt: '' };
        const dialog = openDialog({
          title: 'Custom skill',
          rune: '𐰇',
          body: el('div', { class: 'stack' },
            field({ label: 'Name', onInput: (value) => { draft.name = value; } }),
            field({ label: 'Tagline', onInput: (value) => { draft.tagline = value; } }),
            field({ label: 'Rune', value: draft.rune, onInput: (value) => { draft.rune = value; } }),
            field({
              label: 'System prompt',
              rows: 8,
              placeholder: 'What this skill is for, and how it should answer',
              onInput: (value) => { draft.systemPrompt = value; },
            })),
          actions: [
            button('Cancel', { variant: 'quiet', onClick: () => dialog.close() }),
            button('Create', {
              icon: 'check',
              onClick: async (event) => {
                if (!draft.name.trim() || !draft.systemPrompt.trim()) {
                  toast('A name and a system prompt are required', { tone: 'error' });
                  return;
                }
                event.currentTarget.disabled = true;
                try {
                  await api.post('/api/ai/skills', draft);
                  dialog.close();
                  toast('Skill stored on the phone', { tone: 'ok' });
                  await loadSkills();
                } catch (error) {
                  toast(error.message, { tone: 'error' });
                  event.currentTarget.disabled = false;
                }
              },
            }),
          ],
        });
      },
    });
  }

  async function deleteSkill(skill) {
    try {
      await api.del(`/api/ai/skills/${encodeURIComponent(skill.id)}`);
      if (activeSkill === skill.id) activeSkill = null;
      toast(`Skill '${skill.name}' deleted`, { tone: 'ok' });
      await loadSkills();
      await loadThread();
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  // ------------------------------------------------------------------ thread

  function renderThread() {
    if (!activeSkill) {
      render(threadRoot, state({ title: 'Pick a skill', text: 'The console shows one thread per skill, stored on the phone.' }));
      return;
    }
    if (!messages.length && !streaming) {
      const skill = skills.find((entry) => entry.id === activeSkill);
      const suggested = activeSkill === 'global-macro'
        ? ["How could today's news move Gold / USD?", "Summarize this week's biggest macro risks"]
        : activeSkill === 'daily-brief'
          ? ["Summarize today's economic calendar", 'Which events matter most for my pairs?']
          : [`Analyze Gold / USD with ${skill?.name || 'this skill'}`, 'What should I watch before my next trade?'];
      render(threadRoot, el('div', { class: 'ai-hero' },
        el('div', { class: 'ai-hero-eyebrow' }, sectionLabel('—', `${skill?.name || 'Dossier'} · ${skill?.tagline || 'AI console'}`)),
        el('h1', {}, el('span', { text: 'Ask' }), el('em', { text: skill?.name || 'the console' }), el('span', { text: 'anything.' })),
        el('p', { class: 'ai-hero-sub', text: activeSkill === 'global-macro' ? 'Follow world news and see how it could move the pairs in your journal.' : skill?.tagline || 'Choose a skill and ask the console.' }),
        el('div', { class: 'ai-suggestions' }, mono('TRY ASKING'), suggested.map((prompt) => button(prompt, { variant: 'ghost', onClick: () => fillPrompt(prompt) })))));

      return;
    }
    render(threadRoot, messages.map(messageRow));
    if (streaming) threadRoot.appendChild(streamRow());
    threadRoot.scrollTop = threadRoot.scrollHeight;
  }

  function messageRow(message) {
    const isUser = message.role === 'user';
    return el('div', { class: `msg ${isUser ? 'msg-user' : 'msg-assistant'}` },
      el('div', { class: 'msg-meta' },
        mono(isUser ? 'you' : message.role || 'assistant', 'bone'),
        el('span', { class: 'grow' }),
        mono(fmt.dateTime(message.time))),
      el('div', { class: 'msg-text' }, markdown(message.content || '')));
  }

  function streamRow() {
    return el('div', { class: 'message message--streaming' },
      el('div', { class: 'msg-meta' },
        mono('streaming', 'up'),
        el('span', { class: 'grow' }),
        (streaming.tools || []).length ? mono(`tools · ${streaming.tools.join(', ')}`) : null),
      el('div', { class: 'msg-text' }, markdown(streaming.text || '…')));
  }

  function renderProposals() {
    if (!proposals.length) {
      render(proposalRoot);
      return;
    }
    render(proposalRoot,
      sectionLabel('', 'Proposed alerts — the model drafts, you save'),
      proposals.map((proposal) => el('div', { class: 'proposal' },
        el('div', { class: 'row row--wrap' },
          el('span', { class: 'pair', text: proposal.pair }),
          chip(`${proposal.direction || 'level'} ${proposal.level}`),
          pill(proposal.channel || 'Phone'),
          el('span', { class: 'grow' }),
          button('Save as alert', {
            icon: 'check',
            onClick: async (event) => {
              event.currentTarget.disabled = true;
              try {
                await api.post('/api/alerts', {
                  pair: proposal.pair,
                  target: proposal.level,
                  note: proposal.note || `Proposed by the ${activeSkill} skill`,
                  channel: proposal.channel || 'Phone',
                });
                toast('Alert armed on the phone', { tone: 'ok' });
                proposals = proposals.filter((entry) => entry.id !== proposal.id);
                renderProposals();
              } catch (error) {
                toast(error.message, { tone: 'error', title: 'Not saved' });
                event.currentTarget.disabled = false;
              }
            },
          }),
          button('Dismiss', { variant: 'quiet', onClick: () => { proposals = proposals.filter((entry) => entry.id !== proposal.id); renderProposals(); } })),
        proposal.note ? el('div', { class: 'hint', text: proposal.note }) : null)));
  }

  async function clearThread() {
    if (sending || !activeSkill) return;
    try { await api.del(`/api/ai/threads/${encodeURIComponent(activeSkill)}`); messages = []; renderThread(); }
    catch (error) { toast(error.message, { tone: 'error' }); }
  }
  function renderComposer() {
    const input = field({ label: 'Message', rows: 1, value: draft, placeholder: 'Ask the console…', onInput: (value) => { draft = value; } });
    composerInput = input;
    render(composerRoot,
      el('div', { class: 'ai-dossier-chips' }, pill('ϟ Dossier skill'), button(activeProvider === 'demo' ? 'Demo channel' : activeProvider, { variant: 'quiet', icon: 'key', onClick: () => openDialog({ title: 'Provider keys', body: providerRoot }) })),
      el('div', { class: 'ai-compose-row' }, input, button('Send', { icon: 'send', disabled: sending || !activeSkill, onClick: () => send(draft, input) })),
      el('details', { class: 'ai-tools' }, el('summary', { text: 'Conversation tools' }), statusLine, button('Clear thread', { variant: 'quiet', icon: 'trash', disabled: sending || !messages.length, onClick: clearThread })));
    input.input.addEventListener('keydown', (event) => {
      if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) { event.preventDefault(); send(draft, input); }
    });
  }

  async function send(text, input) {
    const message = (text || '').trim();
    if (!message || !activeSkill || sending) return;
    draft = '';
    sending = true;
    streaming = { runId: '', skillId: activeSkill, text: '', tools: [] };
    messages = [...messages, { role: 'user', content: message, time: Date.now() }];
    renderThread();
    renderComposer();
    renderStatus();
    try {
      const result = await api.post('/api/ai/chat', { skillId: activeSkill, message });
      streaming = null;
      messages = result.messages || messages;
      proposals = [...proposals, ...(result.proposals || [])];
      if (result.error) toast(result.error, { tone: 'error', title: 'Model reported a problem' });
      renderThread();
      renderProposals();
    } catch (error) {
      streaming = null;
      renderThread();
      toast(error.message, { tone: 'error', title: 'Turn failed' });
    } finally {
      sending = false;
      renderComposer();
      renderStatus();
      if (input?.input) input.input.value = '';
    }
  }

  function renderStatus() {
    render(statusLine,
      mono(sending ? 'running a turn…' : 'idle', sending ? 'up' : ''),
      pill(`provider ${activeProvider}`),
      activeProviderConfigured() ? mono('key stored') : mono('no key stored', 'red'));
  }

  function activeProviderConfigured() {
    const entry = providers.find((provider) => provider.id === activeProvider);
    return Boolean(entry && (entry.keyless || entry.hasKey));
  }

  // --------------------------------------------------------------- providers

  // ----------------------------------------------------------- live streaming

  off.push(ctx.bus.on('ai.delta', (data) => {
    if (!data || data.skillId !== activeSkill) return;
    streaming = streaming || { runId: data.runId, skillId: data.skillId, text: '', tools: [] };
    streaming.text += data.text || '';
    const node = threadRoot.lastElementChild;
    if (node?.classList.contains('message--streaming')) {
      render(node.querySelector('.msg-text'), markdown(streaming.text));
      stickToBottom(threadRoot);
    } else {
      renderThread();
    }
  }));

  off.push(ctx.bus.on('ai.round', (data) => {
    if (!data || data.skillId !== activeSkill) return;
    streaming = { runId: data.runId, skillId: data.skillId, text: '', tools: streaming?.tools || [] };
    renderThread();
  }));

  off.push(ctx.bus.on('ai.tool', (data) => {
    if (!data || data.skillId !== activeSkill) return;
    streaming = streaming || { runId: data.runId, skillId: data.skillId, text: '', tools: [] };
    streaming.tools = [...(streaming.tools || []), data.tool].filter(Boolean);
    renderThread();
  }));

  off.push(ctx.bus.on('ai.proposal', (data) => {
    if (!data?.proposal) return;
    proposals = [...proposals, data.proposal];
    renderProposals();
    toast(`${data.proposal.pair} @ ${data.proposal.level} proposed`, { title: 'Draft alert' });
  }));

  off.push(ctx.bus.on('messages.changed', (data) => {
    if (!data || data.skillId !== activeSkill) return;
    messages = data.messages || messages;
    renderThread();
  }));

  off.push(ctx.bus.on('skills.changed', () => { loadSkills(); }));

  off.push(ctx.bus.on('settings.changed', (data) => {
    if (!data?.activeProvider) return;
    activeProvider = data.activeProvider;
    renderStatus();
  }));

  await Promise.all([loadSkills(), loadProviders()]);
  renderComposer();
  renderStatus();
  await loadThread();
  if (params.panel === 'providers') openDialog({ title: 'Provider keys', body: providerRoot });
  if (params.panel === 'skills') newSkillButton().click();

  return () => { container.classList.remove('view--ai'); providerPanel.destroy(); dialogs.forEach((dialog) => dialog.close()); off.forEach((dispose) => dispose()); };
}

function header(feature) {
  return el('div', { class: 'stack', style: { gap: '4px' } },
    sectionLabel(feature.rune || '𐰇', feature.title || 'AI'),
    el('div', { class: 'row row--wrap' },
      el('span', { class: 'hint grow', text: feature.summary || '' }),
      pill(`mirrors ${feature.screen || 'AiScreen'}`)));
}
