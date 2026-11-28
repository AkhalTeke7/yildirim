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
      providers.map((provider) => {
        // Every provider owns a list of named credentials; the list is what the
        // panel shows, so a second key is visible without opening anything.
        const keys = provider.keys || [];
        const keyRow = (key) => el('div', {
          class: 'row row--wrap',
          style: { gap: '8px', padding: '4px 0 4px 12px', borderInlineStart: '2px solid var(--line-faint)' },
        },
        el('div', { class: 'grow stack', style: { gap: '1px' } },
          el('div', { class: 'row', style: { gap: '8px' } },
            el('span', { text: key.name }),
            key.active ? chip('in use', { tone: 'up' }) : null,
            mono(key.apiKey || 'key hidden')),
          mono(`model ${key.model || provider.defaultModel || '—'}${key.baseUrl && key.baseUrl !== provider.baseUrl ? ` · ${key.baseUrl}` : ''}`)),
        el('div', { class: 'row', style: { gap: '6px' } },
          key.active ? null : button('Use', {
            variant: 'quiet',
            onClick: async () => {
              try {
                await api.post('/api/ai/providers/activate', { keyId: key.id });
                toast(`${key.name} is live in chat`, { tone: 'ok' });
                await loadProviders();
              } catch (error) {
                toast(error.message, { tone: 'error' });
              }
            },
          }),
          button('Edit', { variant: 'ghost', icon: 'copy', onClick: () => openProvider(provider, key) }),
          iconButton('trash', {
            title: `Remove ${key.name}`,
            danger: true,
            onClick: async () => {
              try {
                await api.del(`/api/ai/providers/${encodeURIComponent(key.id)}`);
                toast(`${key.name} removed`, { tone: 'ok' });
                await loadProviders();
              } catch (error) {
                toast(error.message, { tone: 'error' });
              }
            },
          })));
        return el('div', {
          class: 'stack',
          style: { padding: '8px 0', borderBottom: '1px solid var(--line-faint)', gap: '6px' },
        },
        el('div', { class: 'row row--wrap', style: { gap: '8px' } },
          el('div', { class: 'grow stack', style: { gap: '2px' } },
            el('div', { class: 'row', style: { gap: '8px' } },
              el('span', { text: provider.name }),
              provider.active ? chip('active', { tone: 'up' }) : null,
              provider.keyless ? mono('no key needed')
                : keys.length === 0 ? mono('no key', 'red')
                  : mono(keys.length === 1 ? `1 key · ${keys[0].name}` : `${keys.length} keys`)),
            el('div', { class: 'hint hint--dim', text: provider.hint || '' })),
          el('div', { class: 'row', style: { gap: '6px' } },
            provider.active || !keys.length ? null : button('Activate', {
              variant: 'quiet',
              onClick: async () => {
                try {
                  await api.post('/api/ai/providers/activate', { keyId: keys[0].id });
                  toast(`${keys[0].name} is live in chat`, { tone: 'ok' });
                  await loadProviders();
                } catch (error) {
                  toast(error.message, { tone: 'error' });
                }
              },
            }),
            provider.keyless ? null : button(keys.length ? 'Add another key' : 'Add a key', {
              variant: 'ghost',
              icon: 'copy',
              onClick: () => openProvider(provider, null),
            }),
            keys.length ? iconButton('trash', {
              title: `Remove every stored key for ${provider.name}`,
              danger: true,
              onClick: async () => {
                try {
                  await api.del(`/api/ai/providers/${encodeURIComponent(provider.id)}`);
                  toast(`${provider.name} keys removed`, { tone: 'ok' });
                  await loadProviders();
                } catch (error) {
                  toast(error.message, { tone: 'error' });
                }
              },
            }) : null)),
        keys.length ? el('div', { class: 'stack', style: { gap: '2px' } }, ...keys.map(keyRow)) : null);
      }),
      el('div', { class: 'hint hint--dim' },
        'Each key keeps its own name, model and endpoint, and one key is live in chat. Keys never leave the phone: the API returns a masked form only, a blank field keeps the stored key, and the literal word clear removes it.'));
  }

  /** The editor writes exactly one credential — an existing key, or a new one. */
  function openProvider(provider, key = null) {
    const draft = {
      id: provider.id,
      keyId: key?.id,
      newKey: !key,
      name: key?.name || '',
      apiKey: '',
      model: key?.model || provider.model || provider.defaultModel || '',
      baseUrl: key?.baseUrl || provider.customBaseUrl || provider.baseUrl || '',
      makeActive: key ? Boolean(key.active) : !(provider.keys || []).length,
    };
    const modelField = field({
      label: 'Model', value: draft.model,
      options: provider.models?.length
        ? [...new Set([draft.model, ...(provider.models || [])].filter(Boolean))].map((model) => [model, model]) : null,
      onInput: (value) => { draft.model = value; }, onChange: (value) => { draft.model = value; },
    });
    const baseField = field({ label: 'Base URL', value: draft.baseUrl, onInput: (value) => { draft.baseUrl = value; } });
    const nameField = field({
      label: 'Key name', value: draft.name,
      placeholder: `e.g. ${provider.name} 2`,
      onInput: (value) => { draft.name = value; },
    });
    const dialog = openDialog({
      title: key ? key.name : `New ${provider.name} key`,
      rune: '𐰇',
      body: el('div', { class: 'stack' },
        key?.hasKey ? mono(`stored key ${key.apiKey || '••••••'}`) : mono('no key stored yet'),
        nameField,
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
          mono('use this key in chat'))),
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
                await api.post('/api/ai/providers', { ...draft, newKey: draft.newKey, makeActive: false });
              }
              const result = await api.post('/api/ai/providers/test', { id: provider.id, keyId: draft.keyId });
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
              await api.post('/api/ai/providers', { ...draft });
              dialog.close();
              toast(`${draft.name || provider.name} stored on the phone`, { tone: 'ok' });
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
