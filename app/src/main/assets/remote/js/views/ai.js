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
import { markdown } from '../markdown.js';
import {
  button, card, chip, el, field, fmt, iconButton, modal, mono, pill, render, sectionLabel, state, stickToBottom, toast,
} from '../ui.js';

export default async function aiView(ctx, container, feature) {
  const off = [];
  container.classList.add('view--ai');

  let skills = [];
  let providers = [];
  let activeProvider = 'demo';
  let activeSkill = null;
  let messages = [];
  let streaming = null; // { runId, skillId, text, tools }
  let proposals = [];
  let sending = false;

  const skillRoot = el('div', { class: 'ai-skill-list' });
  const threadRoot = el('div', { class: 'ai-thread' });
  const composerRoot = el('div', { class: 'ai-composer-dock' });
  const proposalRoot = el('div', { class: 'stack' });
  const providerRoot = el('div', { class: 'stack' });
  const statusLine = el('div', { class: 'row', style: { gap: '8px' } });

  render(container,
    el('div', { class: 'row row--wrap' }, sectionLabel('𐰇', 'AI Console · Dossier Mode'), el('span', { class: 'grow' }), button('Settings', { variant: 'ghost', onClick: () => modal({ title: 'Provider keys', body: providerRoot }) })),
    el('div', { class: 'ai-main remote-ai' },
      el('section', { class: 'ai-rail' }, el('div', { class: 'ai-rail-head' }, sectionLabel('𐰇', 'Skills')), skillRoot, newSkillButton()),
      el('div', { class: 'ai-right' },
        el('section', { class: 'ai-stage' },
          el('div', { class: 'ai-bg', 'aria-hidden': 'true' }, el('div', { class: 'ai-orb ai-orb-a' }), el('div', { class: 'ai-orb ai-orb-b' }), el('div', { class: 'ai-grid' }), el('div', { class: 'ai-vignette' })), threadRoot),
        proposalRoot, el('div', { class: 'ai-composer-chips' }, statusLine), composerRoot)));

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

  async function loadProviders() {
    try {
      const payload = await api.get('/api/ai/providers');
      providers = payload.providers || [];
      activeProvider = payload.active || 'demo';
      renderProviders();
      renderStatus();
    } catch (error) {
      render(providerRoot, state({ title: 'Could not load providers', text: error.message, tone: 'error' }));
    }
  }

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
      variant: 'ghost',
      icon: 'plus',
      onClick: () => {
        const draft = { name: '', tagline: '', rune: '𐰀', systemPrompt: '' };
        const dialog = modal({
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
      render(threadRoot, el('div', { class: 'ai-hero' },
        el('div', { class: 'ai-hero-eyebrow' }, mono('Yildirim · On-device tools')),
        el('h1', {}, 'Your edge, ', el('em', { text: 'decoded.' })),
        el('p', { class: 'ai-hero-sub', text: skills.find((skill) => skill.id === activeSkill)?.tagline || 'Ask the console about the market, your journal, or a price alert.' })));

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

  function renderComposer() {
    let text = '';
    const input = field({
      label: `Message · ${skills.find((skill) => skill.id === activeSkill)?.name || 'no skill'}`,
      rows: 3,
      placeholder: 'Ask about the loaded market, the journal, or an alert level…',
      onInput: (value) => { text = value; },
    });
    render(composerRoot,
      input,
      el('div', { class: 'row row--wrap' },
        button('Send', {
          icon: 'send',
          disabled: sending || !activeSkill,
          onClick: () => send(text, input),
        }),
        button('Clear thread', {
          variant: 'quiet',
          icon: 'trash',
          disabled: sending || !messages.length,
          onClick: async () => {
            try {
              await api.del(`/api/ai/threads/${encodeURIComponent(activeSkill)}`);
              messages = [];
              renderThread();
              toast('Thread cleared on the phone', { tone: 'ok' });
            } catch (error) {
              toast(error.message, { tone: 'error' });
            }
          },
        }),
        mono('local tools run on the device · at most three model rounds per message')));
    input.input.addEventListener('keydown', (event) => {
      if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) { event.preventDefault(); send(text, input); }
    });
  }

  async function send(text, input) {
    const message = (text || '').trim();
    if (!message || !activeSkill || sending) return;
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

  function renderProviders() {
    render(providerRoot,
      providers.map((provider) => el('div', {
        class: 'row row--wrap',
        style: { padding: '8px 0', borderBottom: '1px solid var(--line-faint)', gap: '8px' },
      },
      el('div', { class: 'grow stack', style: { gap: '2px' } },
        el('div', { class: 'row', style: { gap: '8px' } },
          el('span', { text: provider.name }),
          provider.active ? chip('active', { tone: 'up' }) : null,
          provider.keyless ? mono('no key needed') : provider.hasKey ? mono(`key ${provider.apiKey || 'stored'}`) : mono('no key', 'red')),
        el('div', { class: 'hint hint--dim', text: provider.hint || '' }),
        provider.saved ? mono(`model ${provider.model || provider.defaultModel || '—'}`) : null),
      el('div', { class: 'row', style: { gap: '6px' } },
        provider.active ? null : button('Activate', {
          variant: 'quiet',
          onClick: async () => {
            try {
              await api.post('/api/ai/providers/activate', { id: provider.id });
              toast(`${provider.name} is the active provider`, { tone: 'ok' });
              await loadProviders();
            } catch (error) {
              toast(error.message, { tone: 'error' });
            }
          },
        }),
        button('Key', {
          variant: 'ghost',
          icon: 'copy',
          onClick: () => openProvider(provider),
        }),
        provider.saved ? iconButton('trash', {
          title: `Remove the stored key for ${provider.name}`,
          danger: true,
          onClick: async () => {
            try {
              await api.del(`/api/ai/providers/${encodeURIComponent(provider.id)}`);
              toast(`${provider.name} key removed`, { tone: 'ok' });
              await loadProviders();
            } catch (error) {
              toast(error.message, { tone: 'error' });
            }
          },
        }) : null))),
      el('div', { class: 'hint hint--dim' },
        'Keys never leave the phone: the API returns a masked form only, a blank field keeps the stored key, and the literal word clear removes it.'));
  }

  function openProvider(provider) {
    const draft = { apiKey: '', model: provider.model || provider.defaultModel || '', baseUrl: provider.customBaseUrl || provider.baseUrl || '', makeActive: provider.active };
    const dialog = modal({
      title: provider.name,
      rune: '𐰇',
      body: el('div', { class: 'stack' },
        provider.hasKey ? mono(`stored key ${provider.apiKey}`) : mono('no key stored yet'),
        field({
          label: 'API key',
          placeholder: provider.keyless ? 'not needed for this provider' : 'paste the key — or type clear to remove it',
          onInput: (value) => { draft.apiKey = value; },
        }),
        field({
          label: 'Model',
          value: draft.model,
          options: provider.models?.length
            ? [...new Set([draft.model, ...(provider.models || [])].filter(Boolean))].map((model) => [model, model])
            : null,
          onInput: (value) => { draft.model = value; },
          onChange: (value) => { draft.model = value; },
        }),
        field({ label: 'Base URL', value: draft.baseUrl, onInput: (value) => { draft.baseUrl = value; } }),
        el('label', { class: 'row', style: { gap: '8px' } },
          el('input', {
            type: 'checkbox',
            checked: draft.makeActive ? 'checked' : null,
            onChange: (event) => { draft.makeActive = event.target.checked; },
          }),
          mono('make this the active provider'))),
      actions: [
        button('Cancel', { variant: 'quiet', onClick: () => dialog.close() }),
        button('Test', {
          variant: 'ghost',
          icon: 'bolt',
          onClick: async (event) => {
            event.currentTarget.disabled = true;
            try {
              // The API only ever shows a masked key ("sk-••••••••ab12"); saving that
              // back would overwrite the real one, so a masked echo is ignored.
              if (draft.apiKey && !draft.apiKey.includes('\u2022')) {
                await api.post('/api/ai/providers', { ...draft, id: provider.id, makeActive: false });
              }
              const result = await api.post('/api/ai/providers/test', { id: provider.id });
              toast(result.message || 'The provider answered', { tone: 'ok' });
            } catch (error) {
              toast(error.message, { tone: 'error', title: 'Test failed' });
            } finally {
              event.currentTarget.disabled = false;
            }
          },
        }),
        button('Save key', {
          icon: 'check',
          onClick: async (event) => {
            event.currentTarget.disabled = true;
            try {
              await api.post('/api/ai/providers', { ...draft, id: provider.id });
              dialog.close();
              toast(`${provider.name} stored on the phone`, { tone: 'ok' });
              await loadProviders();
            } catch (error) {
              toast(error.message, { tone: 'error' });
              event.currentTarget.disabled = false;
            }
          },
        }),
      ],
    });
  }

  // ----------------------------------------------------------- live streaming

  off.push(ctx.bus.on('ai.delta', (data) => {
    if (!data || data.skillId !== activeSkill) return;
    streaming = streaming || { runId: data.runId, skillId: data.skillId, text: '', tools: [] };
    streaming.text += data.text || '';
    const node = threadRoot.lastElementChild;
    if (node?.classList.contains('message--streaming')) {
      node.querySelector('.message__body').textContent = streaming.text;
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

  return () => { container.classList.remove('view--ai'); off.forEach((dispose) => dispose()); };
}

function header(feature) {
  return el('div', { class: 'stack', style: { gap: '4px' } },
    sectionLabel(feature.rune || '𐰇', feature.title || 'AI'),
    el('div', { class: 'row row--wrap' },
      el('span', { class: 'hint grow', text: feature.summary || '' }),
      pill(`mirrors ${feature.screen || 'AiScreen'}`)));
}
