/** Honest aggregate progress: finished months plus completed days in the active month. */
export function downloadFraction(month, months, completed, total) {
  if (!(months > 0) || total == null || !(total > 0) || completed == null) return null;
  return Math.min(1, Math.max(0, (month + Math.min(1, Math.max(0, completed / total))) / months));
}
export function downloadRing(el, fraction) {
  const known = Number.isFinite(fraction);
  const percent = known ? Math.floor(fraction * 100) : null;
  return el('span', { class: `download-ring${known ? '' : ' is-pending'}`, role: 'progressbar',
    'aria-label': 'Archive download progress', 'aria-valuemin': 0, 'aria-valuemax': 100,
    ...(known ? { 'aria-valuenow': percent } : {}),
    style: `--download-progress:${percent ?? 0}%;` },
    el('span', { class: 'download-ring__value', text: known ? `${percent}%` : '…' }));
}
