/**
 * Desktop mode — NOT in the kit, so it is designed here in the same language:
 * a violet server hero, paired-device tiles, a QR tile with the flower mark,
 * the local name field and the two UI-style cards. Same /api endpoints as the
 * classic server page.
 */

import { getServerInfo, write, SAMPLE } from '../data.js';
import { api } from '../../api.js';
import { switchUi, getUiStyle } from '../../ui-style.js';
import {
  btn, chip, circleBtn, el, flower, hint, icon, input, label, render, tile, titleRow,
} from '../kit.js';

export default async function serverView(ctx) {
  const { status, devices, info } = await getServerInfo();
  const page = el('div', { class: 'b-stack' });
  const url = status.url || ctx.status?.url || location.origin;
  const paired = (devices || []).length;
  const name = input({ value: status.hostname || 'yildirim', label: 'Local name', mono: true });
  let hostname = name.value;
  name.addEventListener('input', () => { hostname = name.value; });

  render(page,
    titleRow('Desktop mode'),
    hint('The phone is the server. Both UIs are served from this address over your own Wi‑Fi.'),
    tile({ tone: 'violet', wide: true, art: 'ab', pad: 'lg' },
      el('div', { class: 'b-row b-row--between' },
        flower({ glyphIcon: 'wifi', color: 'var(--accent)', size: 58 }),
        chip(status.running === false ? 'Stopped' : 'Serving', { sm: true, active: status.running !== false })),
      label('Local address'),
      el('span', { class: 'b-tile__value b-tile__value--md', text: String(url) }),
      hint(`${info?.device || 'This phone'} · everything stays on the LAN`)),
    el('div', { class: 'b-grid' },
      tile({ tone: 'lime', art: 'c', pad: 'lg' }, label('Paired devices'),
        el('span', { class: 'b-tile__value b-tile__value--xl', text: String(paired || 1) }),
        hint(`max ${status.maxDevices || 24}`)),
      tile({ tone: 'navy', art: 'b', pad: 'lg' }, label('State'),
        el('span', { class: 'b-tile__value b-tile__value--md', text: String(status.state || 'running') }),
        hint('Ktor + CIO on the phone'))),
    tile({ wide: true, pad: 'lg', art: 'a' },
      el('div', { class: 'b-row b-row--between' }, label('Pair a browser'),
        circleBtn('refresh', { size: 'sm', variant: 'plain', label: 'New code', onClick: () => ctx.toast('Open Settings → Desktop mode on the phone for a new code') })),
      el('div', { class: 'b-row', style: { gap: '14px', marginTop: '14px' } },
        el('img', {
          src: api.url('/api/remote/qr.png'), alt: 'Pairing QR', loading: 'lazy',
          style: { width: '112px', height: '112px', borderRadius: '18px', background: '#ffffff', padding: '6px' },
          onerror: (event) => { event.currentTarget.replaceWith(flower({ glyphIcon: 'wifi', color: 'var(--accent)', size: 96 })); },
        }),
        el('div', { class: 'b-grow' },
          hint('Scan the code, or type the six digits into the pairing screen.'),
          chip(status.pairingHint ? 'Code on the phone' : 'Pairing ready', { sm: true, active: true })))),
    tile({ wide: true, pad: 'lg' }, label('Local name'), name,
      el('div', { class: 'b-row', style: { marginTop: '12px' } },
        btn('Save name', { icon: 'check', sm: true, onClick: async () => {
          const result = await write('/api/remote/hostname', 'put', { hostname });
          ctx.toast(result.error || 'Local name saved', { tone: result.error ? 'error' : 'ok' });
        } }))),
    ...(paired && devices.length ? [tile({ wide: true, pad: 'lg' }, label('Paired browsers'),
      ...devices.slice(0, 4).map((device) => el('div', { class: 'b-kv' },
        el('span', { text: device.name || 'Browser' }),
        el('span', { class: 'b-kv__v', text: device.lastAddress || 'paired' }))))] : []),
    label('Interface style'),
    el('div', { class: 'b-grid' },
      tile({ selected: getUiStyle() === 'classic', art: 'c', pad: 'lg', click: () => switchUi('classic') },
        flower({ glyphIcon: 'layers', color: 'var(--ink-soft)', size: 44, glyphColor: 'var(--page)' }),
        el('span', { class: 'b-tile__value b-tile__value--md', text: 'Classic' }), hint('The original dashboard')),
      tile({ tone: 'violet', selected: getUiStyle() === 'bento', art: 'ab', pad: 'lg', click: () => switchUi('bento') },
        flower({ glyphIcon: 'grid', color: 'var(--accent)', size: 44 }),
        el('span', { class: 'b-tile__value b-tile__value--md', text: 'Bento' }), hint('This mobile UI'))),
    btn('Stop the server', { icon: 'close', variant: 'quiet', wide: true, onClick: () => ctx.toast('Stop the server from the phone\'s Settings → Desktop mode') }));
  return page;
}
