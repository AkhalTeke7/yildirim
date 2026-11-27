/** Shared provider vault UI: settings and console use the same validated API. */
import { api } from './api.js';
import { button, chip, el, field, iconButton, modal, mono, render, state, toast } from './ui.js';
export function createProviderPanel(providerRoot, onChange = () => {}) {
  let providers = [];
  let disposed = false;
  let generation = 0;
  const dialogs = new Set();
  function openDialog(options) {
    const dialog = modal({ ...options, onClose: () => { dialogs.delete(dialog); options.onClose?.(); } });
    dialogs.add(dialog);
    return dialog;
  }
  async function loadProviders() {
    const request = ++generation;
    try {
      const payload = await api.get('/api/ai/providers');
      if (disposed || request !== generation) return;
      providers = payload.providers || [];
      renderProviders();
      onChange(payload);
    } catch (error) {
      if (!disposed && request === generation) render(providerRoot, state({ title: 'Could not load providers', text: error.message, tone: 'error' }));
    }
  }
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
    const modelField = field({
      label: 'Model', value: draft.model,
      options: provider.models?.length
        ? [...new Set([draft.model, ...(provider.models || [])].filter(Boolean))].map((model) => [model, model]) : null,
      onInput: (value) => { draft.model = value; }, onChange: (value) => { draft.model = value; },
    });
    const baseField = field({ label: 'Base URL', value: draft.baseUrl, onInput: (value) => { draft.baseUrl = value; } });
    const dialog = openDialog({
      title: provider.name,
      rune: '𐰇',
      body: el('div', { class: 'stack' },
        provider.hasKey ? mono(`stored key ${provider.apiKey}`) : mono('no key stored yet'),
        field({
          label: 'API key',
          type: 'password',
          placeholder: provider.keyless ? 'not needed for this provider' : 'paste the key — or type clear to remove it',
          onInput: (value) => { draft.apiKey = value; },
        }),
        modelField,
        provider.freeModel ? button(provider.freeLabel || 'Use free model router', { variant: 'ghost', onClick: () => {
          draft.model = provider.freeModel; draft.baseUrl = provider.baseUrl;
          const control = modelField.querySelector('input, select');
          if (control) control.value = draft.model;
          const baseControl = baseField.querySelector('input');
          if (baseControl) baseControl.value = draft.baseUrl;
        } }) : null,
        el('div', { class: 'hint hint--dim', text: provider.freeNote || 'Free access depends on provider and account pricing.' }),
        baseField,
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


  return { reload: loadProviders, destroy() { disposed = true; generation++; dialogs.forEach((dialog) => dialog.close()); } };
}
