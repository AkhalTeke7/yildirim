/** Style boundary for the shared Classic chart and its body-level UI portals.
 * Use the canonical stylesheet, not a second copy that can drift from Classic.
 * @scope keeps its resets/selectors out of every other Bento destination.
 */
let stylesheet;
async function styles() {
  if (!stylesheet) stylesheet = fetch('/styles/dossier.css').then(async (response) => {
    if (!response.ok) throw new Error('Could not load chart styles');
    const source = await response.text();
    const fonts = source.match(/@font-face\s*\{[^}]*\}/g) || [];
    // :root in the original sheet is the Classic document. Here each surface
    // (including a modal/toast portal) owns those tokens instead of <html>.
    return `${fonts.join('\n')}\n@scope (.b-classic-chart) {\n${source.replace(/@font-face\s*\{[^}]*\}/g, '').replace(/:root\b/g, ':scope')}
:scope {
  --bg: var(--page); --panel: var(--surface); --panel-2: var(--surface-2);
  --bone: var(--ink); --muted: var(--ink-dim); --dim: var(--ink-dim);
  --line: var(--hairline); --line-strong: var(--hairline);
  --filled: var(--accent); --on-filled: var(--on-accent);
  color: var(--bone); font: 14px/1.55 'Inter', sans-serif;
}

/* The instrument picker lives in the Bento chart-section chrome, outside the
   plot: give it the violet tile voice. Icons inside the plot (tools, bars,
   timeframes) stay on the shared Classic line set. */
:scope .chart-card .chart-instrument select {
  background: var(--violet);
  color: var(--on-violet);
  border-color: transparent;
  border-radius: 999px;
  font-family: 'Space Grotesk', sans-serif;
  font-weight: 700;
}
:scope .chart-instrument__control::after { border-color: var(--on-violet); }
:scope .chart-instrument__label { color: var(--ink-dim); }
}`;
  }).catch((error) => { stylesheet = null; throw error; });
  return stylesheet;
}

export async function mountClassicChartSurface(host) {
  if (!document.getElementById('b-classic-chart-styles')) {
    const css = await styles();
    if (!document.getElementById('b-classic-chart-styles')) {
      const style = document.createElement('style');
      style.id = 'b-classic-chart-styles';
      style.textContent = css;
      document.head.append(style);
    }
  }
  host.classList.add('b-classic-chart');
  const portals = new Set();
  const mark = (node) => {
    if (!(node instanceof Element) || !node.matches('.modal-backdrop, .toasts, .tooltip-layer')) return;
    node.classList.add('b-classic-chart');
    portals.add(node);
  };
  // Classic's UI deliberately portals dialogs above the fullscreen chart. Keep
  // the real modal keyboard/focus lifecycle; only add the style boundary.
  const observer = new MutationObserver((records) => {
    for (const record of records) for (const node of record.addedNodes) mark(node);
  });
  observer.observe(document.body, { childList: true });
  document.querySelectorAll('body > .toasts, body > .tooltip-layer').forEach(mark);
  return () => {
    observer.disconnect();
    for (const node of portals) {
      // Close chart-owned dialogs on navigation, including drawing/settings
      // dialogs not held by the Markets view's own modal references.
      if (node.matches('.modal-backdrop')) node.querySelector('button[aria-label="Close"]')?.click();
      else if (node.matches('.toasts')) node.replaceChildren();
      else node.hidden = true;
      node.classList.remove('b-classic-chart');
    }
    host.classList.remove('b-classic-chart');
  };
}
