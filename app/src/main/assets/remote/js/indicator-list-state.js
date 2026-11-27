/** The quick indicator list is a display preference per pane, not per symbol
 * or timeframe. Keep it when a pane is removed/recreated and across visits. */
const KEY = 'chart.indicator-list-open.v1';
const validIndex = index => Number.isInteger(index) && index >= 0 && index < 9;
export function createIndicatorListState(storage) {
  if (storage === undefined) { try { storage = globalThis.localStorage; } catch { storage = null; } }
  let values = {};
  try {
    const saved = JSON.parse(storage?.getItem(KEY) || '{}');
    if (saved && typeof saved === 'object' && !Array.isArray(saved)) {
      for (const [key, value] of Object.entries(saved)) {
        const index = Number(key);
        if (String(index) === key && validIndex(index) && typeof value === 'boolean') values[key] = value;
      }
    }
  } catch { /* Disabled or corrupt storage: the controls still work in memory. */ }
  return {
    get(index) { return validIndex(index) && values[index] === true; },
    set(index, open) {
      if (!validIndex(index)) return;
      values[index] = Boolean(open);
      try { storage?.setItem(KEY, JSON.stringify(values)); } catch { /* Private mode */ }
    },
  };
}
