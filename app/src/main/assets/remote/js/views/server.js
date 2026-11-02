/**
 * Remote Access — the server itself: state, addresses, pairing and devices.
 *
 * This is the browser's view of the same thing the phone's Settings → Remote
 * Access pane shows, driven by the same endpoints (`/api/status`,
 * `/api/remote/pairing-code`, `/api/devices`). It can also stop the server, which
 * is the honest thing to offer: a paired browser is a trusted client of the
 * machine it is talking to.
 */

import { api, logoutDevice, session } from '../api.js';
import {
  button, card, chip, copyText, el, field, fmt, iconButton, mono, pill, render, sectionLabel, state, table, toast,
} from '../ui.js';

export default async function serverView(ctx, container, feature) {
  const off = [];

  let status = null;
  let appInfo = null;
  let devices = [];
  let pairing = null;

  const statusRoot = el('div', { class: 'stack' });
  const addressRoot = el('div', { class: 'stack' });
  const hostnameRoot = el('div', { class: 'stack' });
  const hostnameFeedback = el('div', { class: 'stack', style: { gap: '4px' } });
  let hostnameDraft = null;
  let hostnameSaving = false;
  const hostnameInput = field({
    label: 'Local name (.local)',
    placeholder: 'yildirim',
    onInput: (value) => { hostnameDraft = value; },
  });
  const hostnameSave = button('Save name', {
    variant: 'ghost',
    onClick: async () => {
      hostnameSaving = true;
      hostnameSave.disabled = true;
      try {
        const result = await api.put('/api/remote/hostname', { hostname: hostnameDraft ?? hostnameInput.input.value });
        status = { ...status, ...result.status };
        hostnameDraft = null;
        hostnameInput.input.value = result.hostname;
        renderStatus();
        renderAddress();
        renderHostname();
        await loadPairing();
        toast(`${result.localHostname} saved — Android is updating the advertisement`, { tone: 'ok' });
      } catch (error) {
        toast(error.message, { tone: 'error' });
      } finally {
        hostnameSaving = false;
        hostnameSave.disabled = false;
      }
    },
  });
  const pairingRoot = el('div', { class: 'stack' });
  const deviceRoot = el('div', { class: 'stack' });
  const sessionRoot = el('div', { class: 'stack' });
  const infoRoot = el('div', { class: 'stack' });
  const actionRow = el('div', { class: 'row row--wrap' });

  render(container,
    header(feature),
    card({ title: 'Server', rune: '𐱅', actions: actionRow }, statusRoot),
    el('div', { class: 'grid grid--2' },
      card({ title: 'Address', rune: '𐱅' }, hostnameRoot, addressRoot),
      card({ title: 'Pairing', rune: '𐱅' }, pairingRoot)),
    el('div', { class: 'grid grid--2' },
      card({ title: 'Paired devices', rune: '𐱅' }, deviceRoot),
      card({ title: 'Live sessions', rune: '𐱅' }, sessionRoot)),
    card({ title: 'This phone', rune: '𐱅' }, infoRoot));

  async function load() {
    render(statusRoot, state({ title: 'Reading server state', spin: true }));
    try {
      const [statusPayload, devicesPayload, infoPayload] = await Promise.all([
        api.get('/api/status'),
        api.get('/api/devices'),
        api.get('/api/app/info').catch(() => null),
      ]);
      status = statusPayload;
      devices = devicesPayload.devices || [];
      appInfo = infoPayload;
      paint();
      loadPairing();
    } catch (error) {
      render(statusRoot, state({ title: 'Could not read the server state', text: error.message, tone: 'error' }));
    }
  }

  async function loadPairing() {
    try {
      pairing = await api.get('/api/remote/pairing-code');
      renderPairing();
    } catch (error) {
      render(pairingRoot, state({ title: 'No pairing code', text: error.message, tone: 'error' }));
    }
  }

  function paint() {
    renderStatus();
    renderActions();
    renderAddress();
    renderHostname();
    renderPairing();
    renderDevices();
    renderSessions();
    renderInfo();
  }

  function renderStatus() {
    render(statusRoot,
      el('div', { class: 'row row--wrap' },
        el('span', { class: `pulse ${status.running ? '' : status.error ? 'pulse--alert' : 'pulse--idle'}` }),
        el('span', { class: 'display', style: { fontSize: '18px' }, text: stateLabel(status) }),
        el('span', { class: 'grow' }),
        status.url ? pill(status.url) : null),
      el('div', { class: 'grid grid--3' },
        cell('Port', status.port || status.configuredPort),
        cell('Uptime', status.running ? fmt.duration(status.uptimeMs) : '—'),
        cell('Requests served', fmt.number(status.requestsServed)),
        cell('Browsers connected', fmt.number(status.clients)),
        cell('Paired devices', `${status.devices ?? devices.length} / ${status.maxDevices ?? 24}`),
        cell('Transport', status.transport || '—')),
      status.error
        ? el('div', { class: 'hint', style: { color: 'var(--red)' }, text: status.error })
        : null);
  }

  function stateLabel(payload) {
    if (payload.running) return 'Serving';
    if (payload.error) return 'Failed to bind';
    if (payload.state === 'STARTING') return 'Starting';
    return 'Stopped';
  }

  function cell(label, value) {
    return el('div', { class: 'stat' }, mono(label),
      el('span', { class: 'stat__value', style: { fontSize: '16px' }, text: String(value ?? '—') }));
  }

  function renderActions() {
    render(actionRow,
      button('Reload state', { variant: 'quiet', icon: 'refresh', onClick: load }),
      status?.running
        ? button('Stop the server', {
          variant: 'red',
          icon: 'stop',
          onClick: async (event) => {
            event.currentTarget.disabled = true;
            try {
              await api.post('/api/remote/stop');
              toast('The phone is closing the listener — this page will lose its connection', { tone: 'ok' });
            } catch (error) {
              toast(error.message, { tone: 'error' });
              event.currentTarget.disabled = false;
            }
          },
        })
        : mono('start it from the phone: Settings → Remote access'),
      button('Unpair this browser', {
        variant: 'quiet',
        icon: 'close',
        onClick: async () => {
          try {
            await logoutDevice();
            toast('This browser is no longer paired', { tone: 'ok' });
            window.setTimeout(() => location.reload(), 700);
          } catch (error) {
            toast(error.message, { tone: 'error' });
          }
        },
      }));
  }

  function renderAddress() {
    const addresses = status?.addresses || [];
    const loopback = status?.loopbackUrl || '';
    render(addressRoot,
      status?.url
        ? el('div', { class: 'row row--wrap', style: { gap: '10px' } },
          el('span', { class: 'mono mono--bone', style: { fontSize: '13px', letterSpacing: '0.04em' }, text: status.url }),
          iconButton('copy', {
            title: 'Copy the address',
            onClick: async () => {
              const ok = await copyText(status.url);
              toast(ok ? 'Address copied' : 'The browser refused the clipboard', { tone: ok ? 'ok' : 'error' });
            },
          }))
        : el('div', { class: 'hint', text: 'The phone has no address a computer can reach — it is on mobile data or offline. A carrier IP sits behind NAT, so it is never offered as the dashboard address.' }),
      addresses.length
        ? table({
          columns: [
            { key: 'url', label: 'Address' },
            { key: 'transport', label: 'Network' },
            { key: 'interface', label: 'Interface' },
          ],
          rows: addresses,
          render: (address) => ({
            url: el('span', { class: 'mono-cell', text: address.url || address.host }),
            transport: pill(address.transport || '—'),
            interface: mono(address.interface || '—'),
          }),
        })
        : el('div', { class: 'hint', text: 'No local address yet. Put the phone on the same Wi-Fi as this computer, or turn on USB tethering / hotspot — the list fills in by itself the moment Android brings a network up.' }),
      loopback
        ? el('div', { class: 'hint hint--dim' },
          `On the phone itself the dashboard is at ${loopback} (never "localhost": a browser resolves that to ::1 and the listener is IPv4). If that opens and this page does not, the server is fine and the address is the problem.`)
        : null,
      el('div', { class: 'hint hint--dim' },
        'The listener accepts peers on the local network only, and a request whose Origin is not this host is refused before routing.'));
  }

  function renderHostname() {
    const name = status?.hostname || 'yildirim';
    const port = status?.port || status?.configuredPort || 8080;
    // Keep the input node while status packets arrive: a heartbeat must not steal
    // focus or overwrite a name the user is still typing.
    if (hostnameDraft === null && document.activeElement !== hostnameInput.input) {
      hostnameInput.input.value = name;
    }
    const labels = {
      READY: 'Advertised on this network · follows the phone’s current local IP',
      REGISTERING: 'Advertising the name on this network…',
      UNAVAILABLE: 'Name unavailable — the IP address still works',
      STOPPED: 'Advertised when the server is running',
    };
    const hostsName = /^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/.test(name) ? name : 'yildirim';
    const hostsEntry = status?.address ? `${status.address} ${hostsName}.teke` : '';
    render(hostnameFeedback,
      mono(`http://${name}.local:${port}`),
      el('div', {
        class: 'hint',
        style: { color: status?.hostnameState === 'UNAVAILABLE' ? 'var(--red)' : 'var(--muted)' },
        text: status?.hostnameError || labels[status?.hostnameState] || labels.STOPPED,
      }),
      el('div', { class: 'hint hint--dim' },
        'Same Wi-Fi and mDNS/Bonjour support required. Guest isolation or a VPN may block discovery. ' +
        'Changing the name keeps the port and every pairing; the direct IP remains available below.'),
      el('div', { class: 'hint hint--dim' },
        `For ${hostsName}.teke, add a router DNS record or a hosts entry on each computer. ` +
        'That suffix is not registered by the app. A hosts entry must be updated when the IP changes; .local follows it automatically.'),
      hostsEntry
        ? button('Copy .teke hosts entry', {
          variant: 'quiet', icon: 'copy',
          onClick: async () => {
            const ok = await copyText(hostsEntry);
            toast(ok ? 'Hosts entry copied — add it to the computer’s hosts file' : 'The browser refused the clipboard', { tone: ok ? 'ok' : 'error' });
          },
        })
        : null);
    if (!hostnameRoot.firstChild) {
      render(hostnameRoot, hostnameInput,
        el('div', { class: 'row row--wrap' }, hostnameSave), hostnameFeedback);
    }
    hostnameSave.disabled = hostnameSaving;
  }

  function renderPairing() {
    const port = status?.port || status?.configuredPort || 8080;
    // Prefer live status over a code response fetched before a name/IP change.
    const link = status?.url && pairing?.code ? `${status.url}/#pair=${pairing.code}` : (pairing?.url || '');
    render(pairingRoot,
      pairing?.code
        ? el('div', { class: 'stack', style: { gap: '10px', alignItems: 'center' } },
          el('img', {
            class: 'qr',
            src: api.url(`/api/remote/qr.png?size=512&code=${encodeURIComponent(pairing.code)}&address=${encodeURIComponent(status?.url || '')}`),
            alt: 'QR code carrying the dashboard address and the pairing code',
          }),
          el('div', { class: 'gate__code', text: pairing.code }),
          mono(`expires ${fmt.clock(pairing.expiresAt)} · single use`))
        : state({ title: 'No active code', text: 'Mint one to pair another device.' }),
      el('div', { class: 'row row--wrap', style: { justifyContent: 'center' } },
        button('Mint a new code', {
          variant: 'ghost',
          icon: 'refresh',
          onClick: async (event) => {
            event.currentTarget.disabled = true;
            try {
              pairing = await api.post('/api/remote/pairing-code');
              renderPairing();
              toast(`New code ${pairing.code}`, { tone: 'ok' });
            } catch (error) {
              toast(error.message, { tone: 'error' });
            } finally {
              event.currentTarget.disabled = false;
            }
          },
        }),
        link
          ? button('Copy pairing link', {
            variant: 'quiet',
            icon: 'link',
            onClick: async () => {
              const ok = await copyText(link);
              toast(ok ? 'Pairing link copied' : 'The browser refused the clipboard', { tone: ok ? 'ok' : 'error' });
            },
          })
          : null),
      el('div', { class: 'hint hint--dim', style: { textAlign: 'center' } },
        `A new device opens ${status?.url || `http://<phone-ip>:${port}`}, types this code, and receives a token. Five wrong attempts burn the code.`));
  }

  function renderDevices() {
    if (!devices.length) {
      render(deviceRoot, state({
        title: 'Only this browser',
        text: 'Every pairing is listed here with the address it last used. Revoking drops its sockets immediately.',
      }));
      return;
    }
    render(deviceRoot,
      table({
        columns: [
          { key: 'name', label: 'Device' },
          { key: 'address', label: 'Last address' },
          { key: 'seen', label: 'Last seen' },
          { key: 'requests', label: 'Requests', numeric: true },
          { key: 'actions', label: '', numeric: true },
        ],
        rows: devices,
        render: (device) => ({
          name: el('div', { class: 'stack', style: { gap: '2px' } },
            el('span', { text: device.name }),
            device.id === myDeviceId() ? chip('this browser', { tone: 'up' }) : null),
          address: mono(device.lastAddress || '—'),
          seen: mono(fmt.relative(device.lastSeenAt)),
          requests: fmt.number(device.requests),
          actions: iconButton('trash', {
            title: `Revoke ${device.name}`,
            danger: true,
            onClick: () => revoke(device),
          }),
        }),
      }),
      button('Revoke every device', {
        variant: 'red',
        icon: 'trash',
        onClick: async () => {
          try {
            const result = await api.del('/api/devices');
            toast(result.message || 'All pairings revoked', { tone: 'ok' });
            window.setTimeout(() => location.reload(), 900);
          } catch (error) {
            toast(error.message, { tone: 'error' });
          }
        },
      }));
  }

  function myDeviceId() {
    return status?.device?.id || '';
  }

  async function revoke(device) {
    if (device.id === myDeviceId()) {
      toast('Use "Unpair this browser" to revoke your own access', { tone: 'error' });
      return;
    }
    try {
      await api.del(`/api/devices/${encodeURIComponent(device.id)}`);
      toast(`'${device.name}' can no longer connect`, { tone: 'ok' });
    } catch (error) {
      toast(error.message, { tone: 'error' });
    }
  }

  function renderSessions() {
    const sessions = status?.sessions || [];
    if (!sessions.length) {
      render(sessionRoot, state({ title: 'No open socket', text: 'A session appears here the moment a browser connects to /ws.' }));
      return;
    }
    render(sessionRoot, table({
      columns: [
        { key: 'name', label: 'Browser' },
        { key: 'address', label: 'Address' },
        { key: 'since', label: 'Connected' },
      ],
      rows: sessions,
      render: (client) => ({
        name: client.name || 'unnamed',
        address: mono(client.address || '—'),
        since: mono(fmt.relative(client.connectedAt)),
      }),
    }));
  }

  function renderInfo() {
    if (!appInfo) {
      render(infoRoot, mono('application information unavailable'));
      return;
    }
    const server = appInfo.server || {};
    const groups = appInfo.features || [];
    const operations = groups.reduce((sum, group) => sum +
      (group.capabilities || []).reduce((inner, capability) => inner + (capability.operations || []).length, 0), 0);
    render(infoRoot,
      el('div', { class: 'grid grid--3' },
        cell('App', `${appInfo.name || '—'} ${appInfo.versionName || ''}`.trim()),
        cell('Handset', appInfo.device || '—'),
        cell('Android', `${appInfo.androidRelease || ''} (SDK ${appInfo.androidSdk || '—'})`),
        cell('Engine', `${server.engine || 'Ktor CIO'} ${server.ktor || ''}`.trim()),
        cell('Port range', server.portRange || '—'),
        cell('Build', appInfo.debugBuild ? 'debug' : 'release'),
        cell('Paired as', appInfo.client?.name || '—'),
        cell('Max sockets', server.maxClients ?? '—'),
        cell('Local only', server.localOnly ? 'yes' : 'no')),
      el('div', { class: 'hint hint--dim' },
        `The registry served with this payload declares ${groups.length} feature group(s) and ${operations} endpoint(s); it is what built this page's navigation.`));
  }

  off.push(ctx.bus.on('server.status', (data) => {
    if (!data) return;
    const addressChanged = status?.url !== data.url;
    // Broadcasts are shared, not personalized: retain this browser's identity
    // and the session list from its authenticated /api/status response.
    status = { ...status, ...data, device: status?.device, sessions: status?.sessions };
    renderStatus();
    renderActions();
    renderAddress();
    renderHostname();
    renderPairing();
    if (addressChanged) loadPairing();
  }));

  off.push(ctx.bus.on('devices.changed', (data) => {
    if (!data?.devices) return;
    devices = data.devices;
    renderDevices();
  }));

  off.push(ctx.bus.on('clients.changed', (data) => {
    if (!data) return;
    status = { ...status, clients: data.count ?? status?.clients };
    renderStatus();
  }));

  await load();

  return () => off.forEach((dispose) => dispose());
}

function header(feature) {
  return el('div', { class: 'stack', style: { gap: '4px' } },
    sectionLabel(feature.rune || '𐱅', feature.title || 'Remote access'),
    el('div', { class: 'row row--wrap' },
      el('span', { class: 'hint grow', text: feature.summary || '' }),
      session.paired ? pill('paired') : pill('not paired')));
}
