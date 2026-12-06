/** A release needs both a passed timestamp and a published actual (zero is valid). */
export function isReleased(event, now = Date.now()) {
  const actual = String(event.actual ?? '').trim().toLowerCase();
  return Number.isFinite(Number(event.time)) && Number(event.time) <= now &&
    actual !== '' && !['-', '—', 'n/a', 'null'].includes(actual);
}
