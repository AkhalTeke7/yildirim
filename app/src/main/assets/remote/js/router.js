/**
 * Hash router.
 *
 * Hashes instead of paths so the phone's asset handler never has to guess whether
 * `/journal/12` is a file or a view — and a reload of a deep link just works.
 */

export function createRouter({ routes, fallback, onNavigate }) {
  let current = null;
  let dispose = null;
  let generation = 0;

  function parse() {
    const raw = location.hash.replace(/^#/, '');
    if (!raw || raw.startsWith('pair=')) return { path: fallback, params: {} };
    const [path, search] = raw.split('?');
    const segments = path.split('/').filter(Boolean);
    const params = Object.fromEntries(new URLSearchParams(search || ''));
    return { path: `/${segments.join('/')}` || `/${fallback}`, segments, params };
  }

  function resolve(path) {
    return routes.find((route) => route.id === path.replace(/^\//, '')) || null;
  }

  function teardownCurrent() {
    const finished = dispose;
    dispose = null;
    if (!finished) return;
    try {
      finished();
    } catch (error) {
      console.error('[router] teardown failed', error);
    }
  }

  async function render() {
    // Navigating is faster than a view can load its first payload, so each render
    // carries a generation number: a view that finishes after the user has moved
    // on is torn down immediately instead of leaking its subscriptions.
    const started = ++generation;
    const { path, params } = parse();
    const route = resolve(path);
    if (!route) {
      go(fallback);
      return;
    }
    teardownCurrent();
    current = route;
    onNavigate?.(route, params);
    const teardown = await route.mount(params);
    if (typeof teardown !== 'function') return;
    if (started !== generation) {
      teardown();
      return;
    }
    dispose = teardown;
  }

  function go(path) {
    const target = path.startsWith('#') ? path : `#/${path.replace(/^\//, '')}`;
    if (location.hash === target) {
      render();
      return;
    }
    location.hash = target;
  }

  window.addEventListener('hashchange', render);

  return {
    start() {
      render();
    },
    go,
    refresh() {
      render();
    },
    get current() {
      return current;
    },
    get path() {
      return parse().path;
    },
  };
}

/** Reads `#pair=123456` — the shape the phone's QR encodes — then clears it. */
export function takePairingCode() {
  const raw = location.hash.replace(/^#/, '');
  if (!raw.startsWith('pair=')) return '';
  const code = decodeURIComponent(raw.slice(5)).trim();
  history.replaceState(null, '', `${location.pathname}${location.search}#/`);
  return code;
}
