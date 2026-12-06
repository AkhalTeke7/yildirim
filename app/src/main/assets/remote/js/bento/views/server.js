import { region, renderWorkspace } from '../desktop.js';
/**
 * Desktop mode — the phone's own server state, pairing and device controls.
 * Same endpoints and payloads as Classic's `views/server.js`, drawn with Bento.
 */
import { logoutDevice, session } from '../../api.js';
import {
  api, report, getStatus, getDevices, getAppInfo, newPairingCode, readPairingCode,
  stopServer, setHostname, revokeDevice, revokeAllDevices,
} from '../actions.js';
import { btn, chip, circleBtn, el, hint, input, label, mono, tile, titleRow } from '../kit.js';

export default async function serverView(ctx) {
  const page = el('div', { class: 'b-stack' });
  let status = null;
  let devices = { devices: [], sessions: [] };
  let info = null;
  let pairing = null;

  async function reload() {
    const [a, b, c] = await Promise.all([getStatus(), getDevices(), getAppInfo().catch(() => null)]);
    status = a; devices = b || { devices: [], sessions: [] }; info = c;
    try { pairing = await readPairingCode(); } catch { pairing = null; }
    paint();
  }
  async function act(call, message) {
    const answer = await report(ctx, call, message);
    if (answer.ok) await reload();
    return answer;
  }
  async function copy(value) {
    try { await navigator.clipboard.writeText(value); ctx.toast('Address copied', { tone: 'ok' }); }
    catch (error) { ctx.toast(error.message || 'Clipboard refused', { tone: 'error' }); }
  }
  function clientCard(name, detail, action) {
    return tile({ pad: 'lg', class: 'b-client-card' }, label('Browser connection'),
      el('strong', { text: name || 'Unnamed browser' }), detail ? hint(detail) : null, action);
  }
  function serverStat(name, value, suffix = '') {
    return el('div', { class: 'b-server-stat' }, label(name),
      el('span', { class: 'b-server-stat__value' },
        el('span', { text: String(value) }),
        suffix ? el('small', { class: 'b-server-stat__suffix', text: suffix }) : null));
  }
  function paint() {
    if (!status) return;
    const hostname = input({ value: status.hostname || '', label: 'Local name (.local)', placeholder: 'yildirim', icon: 'globe', badgeSize: 26 });
    const refresh = () => circleBtn('refresh', { size: 'sm', variant: 'plain', label: 'Reload', onClick: reload });
    ctx.headerActions?.replaceChildren(refresh());
    renderWorkspace(page, 'server',
      region('heading', titleRow('Desktop mode', { right: el('span', { class: ctx.headerActions ? 'b-handset-heading-actions' : '' }, refresh()) })),
      region('status',
        el('div', { class: 'b-server-kicker b-mono', text: '02 · Server status' }),
        tile({ tone: status.running ? 'lime' : 'plum', wide: true, pad: 'lg', class: 'b-server-status' },
          label('Server'),
          el('span', { class: 'b-tile__value b-server-status__value',
            text: status.running ? 'Serving' : status.error ? 'Failed to bind' : status.state || 'Stopped' }),
          hint([...new Set([status.ipUrl || status.url || location.origin, status.hostnameUrl].filter(Boolean))].join(' · '), 'b-server-status__url'),
          el('div', { class: 'b-server-stats' },
            serverStat('Port', status.port || status.configuredPort || '—'),
            serverStat('Requests', status.requestsServed ?? 0),
            serverStat('Browsers', status.clients ?? (devices.sessions || []).length),
            serverStat('Paired', status.devices ?? (devices.devices || []).length, `/ ${status.maxDevices || 24}`)))),
      region('address', tile({ wide: true, pad: 'lg', class: 'b-address-card b-form-card' }, label('01 · Reach this phone'), titleRow('Connection addresses'),
        ...[['Dashboard', status.url], ['Local name', status.hostnameUrl], ['This phone only', /^(localhost|127\.0\.0\.1|\[::1\])$/.test(location.hostname) ? status.loopbackUrl : null]]
          .filter(([, value]) => value && value !== location.origin)
          .map(([name, value]) => el('div', { class: 'b-address-row' }, label(name), mono(value),
            btn('Copy', { sm: true, variant: 'ghost', onClick: () => copy(value) }))),
        status.vpnActive ? hint('VPN detected: enable local network access on both devices or pause the VPN. Guest Wi-Fi can also isolate devices.') : null,
        label('Local hostname'), hostname,
        btn('Save local name', { sm: true, icon: 'check', bareIcon: true, plainIcon: true, onClick: () => act(() => setHostname(hostname.value.trim()), 'Local name saved') }))),
      // The code, its countdown and the address read as one block on the left;
      // the code the phone shows sits beside them at the size it is scanned at.
      region('pairing', tile({ tone: 'violet', wide: true, pad: 'lg', class: 'b-pairing-card' },
        el('div', { class: 'b-pairing-card__head' },
          label('02 · Pair a browser'),
          chip(pairing ? `expires in ${pairing.remainingSeconds ?? 0}s` : 'no code', { sm: true, active: Boolean(pairing) })),
        pairing ? el('div', { class: 'b-pairing-card__body' },
          el('div', { class: 'b-pairing-card__details' },
            el('strong', { class: 'b-pairing-card__code', text: pairing.code || '—' }),
            el('div', { class: 'b-pairing-card__url' },
              label('Open this address in the browser'),
              mono(pairing.url || ''))),
          el('div', { class: 'b-pairing-card__qr' },
            el('img', { src: api.url('/api/remote/qr.png?size=320'), alt: 'Pairing QR code' }),
            label('Scan to pair')))
          : hint('No active pairing code. Issue one for the browser you want to connect.'),
        btn(pairing ? 'New pairing code' : 'Issue a pairing code',
          { icon: 'refresh', wide: true, onClick: () => act(newPairingCode, 'New pairing code issued') }))),
      region('devices', tile({ wide: true, pad: 'lg' }, label('Paired devices'),
        ...(devices.devices || []).map((device) => clientCard(device.name || device.id, device.address || device.lastSeen || '',
          btn('Revoke', { sm: true, variant: 'quiet', onClick: () => act(() => revokeDevice(device.id), 'Device revoked') }))),
        (devices.devices || []).length ? btn('Revoke every device', { sm: true, variant: 'quiet', onClick: () => act(revokeAllDevices, 'All pairings revoked') }) : hint('No paired browsers.'))),
      region('sessions', tile({ wide: true, pad: 'lg' }, label('Live sessions'),
        ...(devices.sessions || []).map((client) => clientCard(client.name || client.id, client.address || '', chip('Connected', { active: true, sm: true }))),
        !(devices.sessions || []).length ? hint('No live browser sessions.') : null)),
      region('info', tile({ wide: true, pad: 'lg' }, label('This phone'),
        mono(info ? `${info.appName || 'Yildirim'} ${info.versionName || ''}` : 'Version unavailable'))),
      region('actions', el('div', { class: 'b-grid' },
        btn('Stop the server', { variant: 'quiet', onClick: () => act(stopServer, 'Server stopping') }),
        btn('Unpair this browser', { variant: 'quiet', onClick: unpair }))));
  }
  async function unpair() {
    try { await logoutDevice(); } catch { session.clear(); }
    ctx.toast('This browser is no longer paired', { tone: 'ok' });
    window.setTimeout(() => location.reload(), 700);
  }
  await reload();
  const off = [ctx.on?.('server.status', () => reload()), ctx.on?.('devices.changed', () => reload())].filter(Boolean);
  return { node: page, dispose: () => off.forEach((dispose) => dispose()) };
}
