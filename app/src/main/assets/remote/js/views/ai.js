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
  button, card, chip, download, el, field, fmt, icon, iconButton, modal, mono, pill, render, sectionLabel, state, stickToBottom, toast,
} from '../ui.js';

const AI_STARTERS = {
  'daily-brief': [
    { title: 'Build today’s cross-market brief', tag: 'DRIVERS · CATALYSTS · IMPACT' },
    { title: 'Which catalysts matter most today?', tag: 'EVENTS · RISK · BIAS' },
    { title: 'Compare risk across major markets', tag: 'GOLD · INDICES · FX · BTC' },
  ],
  'global-macro': [
    { title: 'Which macro forces are moving markets?', tag: 'GROWTH · INFLATION · POLICY' },
    { title: 'Map the dollar, yields and risk appetite', tag: 'CROSS-ASSET · TURNING POINTS' },
    { title: 'Where are regional narratives diverging?', tag: 'US · EUROPE · ASIA' },
  ],
  'market-analyst': [
    { title: 'Read the current structure on Gold / USD', tag: 'BIAS · LEVELS · INVALIDATION' },
    { title: 'Where is momentum shifting on NASDAQ / USD?', tag: 'DIVERGENCE · SESSION FLOW' },
    { title: 'Map key levels on BTC / USD for the week', tag: 'WEEKLY ROADMAP' },
  ],
  'alert-architect': [
    { title: 'Draft a precise alert plan for Gold / USD', tag: 'LEVEL · DIRECTION · CONFIRMATION' },
    { title: 'Which level invalidates this BTC setup?', tag: 'RISK · TRIGGER · INVALIDATION' },
    { title: 'Build confirmation rules for EUR / USD', tag: 'CONDITIONS · ALERT NOTE' },
  ],
  'journal-coach': [
    { title: 'Review my latest trade for process', tag: 'DECISION · OUTCOME · LESSON' },
    { title: 'Which habit is costing me the most?', tag: 'PATTERNS · EXECUTION' },
    { title: 'Turn a losing trade into a practice plan', tag: 'REFLECTION · NEXT ACTION' },
  ],
  'macro-news': [
    { title: 'What high-impact events are ahead?', tag: 'CALENDAR · EXPOSURE · RISK' },
    { title: 'Explain the reaction to the latest release', tag: 'ACTUAL · EXPECTATIONS · PRICE' },
    { title: 'Which headlines could change the bias?', tag: 'NARRATIVE · CATALYSTS' },
  ],
  'order-blocks': [
    { title: 'Find fresh order blocks on BTC / USD 15m', tag: 'ZONES · VALIDITY · INVALIDATION' },
    { title: 'Which zones are still unmitigated?', tag: 'STRUCTURE · MITIGATION' },
    { title: 'Compare Tier A and Tier B setups', tag: 'QUALITY · RISK · CONFIRMATION' },
  ],
};
function startersFor(skill) {
  if (AI_STARTERS[skill?.id]) return AI_STARTERS[skill.id];
  const name = skill?.name || 'This skill';
  const focus = skill?.tagline || name;
  return [
    { title: `How can ${name} help with this market?`, tag: `${focus} · MARKET READ` },
    { title: `Apply ${name} to Gold / USD`, tag: 'BIAS · RISK · INVALIDATION' },
    { title: `Build a ${focus} checklist`, tag: 'PROCESS · NEXT STEPS' },
  ];
}

export default async function aiView(ctx, container, feature, params = {}) {
  const off = [];
  const dialogs = new Set();
  function openDialog(options) {
    const dialog = modal({ ...options, onClose: () => { dialogs.delete(dialog); options.onClose?.(); } });
    dialogs.add(dialog);
    return dialog;
  }
  container.classList.add('view--ai');

  let wipeDot = null;
  let skills = [];
  let providers = [];
  let activeProvider = 'demo';
  let activeKey = 'demo';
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
  const railCount = el('span', { class: 'ai-rail-count', text: '00' });
  const threadRoot = el('div', { class: 'ai-thread' });
  const composerRoot = el('div', { class: 'ai-composer-dock' });
  const proposalRoot = el('div', { class: 'stack' });
  const providerRoot = el('div', { class: 'stack' });
  const providerPanel = createProviderPanel(providerRoot, (payload) => {
    providers = payload.providers || [];
    activeProvider = payload.active || 'demo';
    activeKey = payload.activeKey || 'demo';
    renderComposer();
  });

  // The wipe button carries a red dot only while this skill has a stored thread.
  const newChatButton = el('button', {
    class: 'ai-newchat', type: 'button', title: 'New chat',
    onClick: () => {
      if (messages.length && !window.confirm('Clear this skill’s thread and start a new chat?')) return;
      clearThread();
    },
  }, icon('pencil'), el('span', { text: 'NEW CHAT' }));
  const exportButton = el('button', {
    class: 'ai-cache-btn', type: 'button', title: 'Download every AI thread as JSON', onClick: () => exportHistory(),
  }, icon('download'), el('span', { text: 'Export' }));
  const clearCacheButton = el('button', {
    class: 'ai-cache-btn ghost', type: 'button', title: 'Clear the view cache, keep the history', onClick: () => clearViewCache(),
  }, icon('eraser'), el('span', { text: 'Clear cache' }));
  wipeDot = el('span', { class: 'ai-wipe-dot', 'aria-hidden': 'true', style: { display: messages.length ? '' : 'none' } });
  const wipeButton = el('button', {
    class: 'ai-cache-btn ghost danger', type: 'button', title: 'Delete every AI thread on the phone', onClick: () => wipeHistory(),
  }, icon('trash'), el('span', { text: 'Wipe' }), wipeDot);
  // Moved to the composer dock next to the Daily Brief chip: export/cache/wipe are page actions, not rail navigation.
  const cacheBar = el('div', { class: 'ai-cache-bar' }, exportButton, clearCacheButton, wipeButton);

  // Full-bleed light sheet, like the reference console: a thin header strip, the
  // skill rail (header, cards, dashed New skill), and the stage + composer on the right.
  render(container,
    el('div', { class: 'ai-main remote-ai' },
      el('header', { class: 'ai-sheet-head' },
        el('span', { class: 'ai-sheet-head__label' }, el('span', { class: 'ai-sheet-head__rune', text: '𐰇' }), el('span', { text: 'AI Console · Dossier Mode' })),
        el('span', { class: 'grow' }),
        button('Settings', { variant: 'ghost', onClick: () => openDialog({ title: 'Provider keys', body: providerRoot }) })),
      el('section', { class: 'ai-rail' },
        el('div', { class: 'ai-rail-head' },
          el('span', { class: 'tag' }, el('span', { class: 'ai-sheet-rune', text: '𐰇' }), el('span', { text: 'Skills' })),
          railCount),
        skillRoot,
        newSkillButton(),
        el('div', { class: 'ai-rail-foot' },
          newChatButton, cacheBar)),
      el('div', { class: 'ai-right' },
        el('section', { class: 'ai-stage' },
          el('div', { class: 'ai-bg', 'aria-hidden': 'true' }, el('div', { class: 'ai-grid' })), threadRoot),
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
    railCount.textContent = String(skills.length).padStart(2, '0');
    render(skillRoot,
      skills.map((skill) => el('button', {
        class: ['ai-skill', skill.id === activeSkill ? 'active' : ''].join(' ').trim(),
        type: 'button',
        'aria-current': skill.id === activeSkill ? 'page' : null,
        onClick: () => {
          if (sending) { toast('Wait for the current reply before changing skill'); return; }
          activeSkill = skill.id;
          renderSkills();
          loadThread();
        },
      },
      el('span', { class: 'ai-skill-glyph', text: skill.rune || '𐰀' }),
      el('span', { class: 'ai-skill-copy' },
        el('span', { class: 'ai-skill-name', text: skill.name }),
        el('span', { class: 'ai-skill-tag', text: (skill.tagline || 'AI console').toUpperCase() })),
      skill.builtin
        ? el('span', { class: 'ai-skill-builtin', text: 'CORE' })
        : el('span', { class: 'ai-skill-custom' },
          el('span', { class: 'ai-skill-builtin', text: 'CUSTOM' }),
          iconButton('trash', { title: `Delete ${skill.name}`, danger: true, onClick: (event) => { event.stopPropagation(); deleteSkill(skill); } })))));
  }

  function newSkillButton() {
    return el('button', {
      class: 'ai-skill-new', type: 'button', title: 'New skill',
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
    }, icon('plus'), el('span', { text: 'New skill' }));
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
      const prompts = startersFor(skill);
      render(threadRoot, el('div', { class: 'ai-hero' },
        el('div', { class: 'ai-hero-kicker' }, el('span', { class: 'ai-hero-kicker__tick' }), el('span', { text: `${skill?.name || 'Dossier'} · ${skill?.tagline || 'AI console'}`.toUpperCase() })),
        el('h1', {}, el('span', { text: 'What should ' }), el('em', { text: skill?.name || 'the market' }), el('span', { text: ' explore?' })),
        el('p', { class: 'ai-hero-sub', text: 'FULL-SCREEN AI CONSOLE — PICK A SKILL, ASK, WATCH THE ANSWER STREAM IN. KEYS STAY SERVER-SIDE, NEVER IN THE BROWSER.' }),
        el('div', { class: 'ai-suggestions' }, prompts.map((prompt, index) =>
          el('button', {
            class: 'ai-prompt', type: 'button', 'data-prompt': prompt.title,
            onClick: () => fillPrompt(prompt.title),
          },
          el('span', { class: 'ai-prompt__kicker', text: `${String(index + 1).padStart(2, '0')} //` }),
          el('span', { class: 'ai-prompt__title', text: prompt.title }),
          el('span', { class: 'ai-prompt__tag', text: prompt.tag }))))));

      return;
    }
    render(threadRoot, messages.map(messageRow));
    if (streaming) threadRoot.appendChild(streamRow());
    threadRoot.scrollTop = threadRoot.scrollHeight;
    if (wipeDot) wipeDot.style.display = messages.length ? '' : 'none';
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
  function providerLabel() {
    if (activeProvider === 'demo') return 'OFFLINE APP GUIDE';
    const entry = providers.find((provider) => provider.id === activeProvider);
    const keys = entry?.keys || [];
    const key = keys.find((item) => item.id === activeKey) || keys[0] || null;
    const name = entry?.requiresBaseUrl && (key?.baseUrl || entry?.customBaseUrl) ? 'CUSTOM ENDPOINT' : (entry?.name || activeProvider);
    // With more than one key the label names the live one.
    const model = (key?.model || entry?.model || entry?.defaultModel || '').trim();
    const which = key && keys.length > 1 ? ` · ${key.name}` : '';
    return `${name}${which}${model ? ` · ${model}` : ''}`.toUpperCase();
  }

  function renderComposer() {
    const skill = skills.find((entry) => entry.id === activeSkill);
    const input = field({ label: 'Message', rows: 1, value: draft, placeholder: 'Ask the console…  (Enter to send · Shift+Enter for a new line)', onInput: (value) => { draft = value; } });
    composerInput = input;
    const providerButton = button(providerLabel(), { variant: 'quiet', icon: 'globe', onClick: () => openDialog({ title: 'Provider keys', body: providerRoot }) });
    providerButton.classList.add('ai-chip', 'ai-chip--provider');
    render(composerRoot,
      el('div', { class: 'ai-composer-wrap' },
        el('div', { class: 'ai-dossier-chips' },
          el('span', { class: 'ai-chip ai-chip--skill' },
            el('span', { class: 'ai-chip__rune', text: skill?.rune || '𐰴' }),
            el('span', { text: (skill?.name || 'Console').toUpperCase() })),
          providerButton),
        el('div', { class: 'ai-compose-row' },
          el('button', {
            class: 'ai-attach', type: 'button', title: 'Attachments are not supported yet',
            onClick: () => toast('Attachments are not wired up on this phone yet', { tone: 'error' }),
          }, icon('paperclip')),
          input,
          button('Send', { icon: 'arrowUp', disabled: sending || !activeSkill, onClick: () => send(draft, input) })),
        el('div', { class: 'ai-composer-foot' },
          el('span', { class: 'hints' },
            el('kbd', { text: 'ENTER' }), el('span', { text: ' SEND' }),
            el('span', { class: 'ai-hint-sep', text: '·' }),
            el('kbd', { text: 'SHIFT + ENTER' }), el('span', { text: ' NEWLINE' }),
            el('span', { class: 'ai-hint-sep', text: '·' }),
            el('kbd', { text: 'CTRL + K' }), el('span', { text: ' FOCUS' })))));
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
      if (input?.input) input.input.value = '';
    }
  }

  /** Export → download every AI thread from the phone as one JSON document. */
  async function exportHistory() {
    try {
      const payload = await api.get('/api/ai/export');
      download(`ai-history-${new Date().toISOString().slice(0, 10)}.json`, JSON.stringify(payload, null, 2));
      toast('Chat history downloaded as JSON', { tone: 'ok' });
    } catch (error) {
      toast(error.message, { tone: 'error', title: 'Export failed' });
    }
  }

  /** Clear cache → reset this view's ephemeral state, keep the phone's history. */
  function clearViewCache() {
    draft = '';
    streaming = null;
    proposals = [];
    if (composerInput) {
      composerInput.input.value = '';
      composerInput.input.dispatchEvent(new window.Event('input'));
    }
    Promise.all([loadSkills(), loadProviders()]).then(() => loadThread());
    renderComposer();
    toast('Cache cleared — history kept', { tone: 'ok' });
  }

  /** Wipe → delete every AI thread stored on the phone (with a confirm). */
  async function wipeHistory() {
    if (sending) { toast('A turn is still running', { tone: 'error' }); return; }
    if (!window.confirm('Delete every AI thread on the phone? This cannot be undone.')) return;
    try {
      await api.del('/api/ai/messages');
      messages = [];
      proposals = [];
      draft = '';
      streaming = null;
      if (composerInput) composerInput.input.value = '';
      renderThread();
      renderComposer();
      toast('History + cache cleared', { tone: 'warn' });
    } catch (error) {
      toast(error.message, { tone: 'error', title: 'Wipe failed' });
    }
  }

  function syncWipeDot() {
    if (wipeDot) wipeDot.style.display = messages.length ? '' : 'none';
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
    activeKey = data.activeKey || activeKey;
    renderComposer();
  }));

  await Promise.all([loadSkills(), loadProviders()]);
  renderComposer();
  await loadThread();
  syncWipeDot();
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
