/**
 * What a replay simulation actually did — the live section's rule, applied to
 * revealed replay bars.
 *
 * A drawing is traced (`positionTrace`) because the chart has to guess which bar
 * came first. A *simulation* is not a guess: the replay advanced it bar by bar
 * with `advanceHistoryTrade`, so its `reason` is already `STOP`, `TARGET` or
 * `MANUAL` and its `net` is already booked. Sending that trade to the journal
 * used to hand the sheet only `open: true` and let the entry file itself as a
 * stopped trade that still read OPEN.
 *
 * The verdict vocabulary (`open` / `stop` / `target`) is the phone's
 * `JournalResolver` vocabulary, so a simulated stop and a live stop file the same
 * row. A negative net is never filed as a win, whatever the label says.
 */
export function simulationVerdict(simulation) {
  const position = simulation?.position;
  if (!position) return null;
  const entry = Number(position.entry);
  const quantity = Number(position.quantity);
  const net = Number(simulation.net);
  const percent = Number.isFinite(entry) && entry > 0 && Number.isFinite(quantity) && quantity > 0 && Number.isFinite(net)
    ? (100 * net) / (entry * quantity)
    : null;
  const levels = {
    direction: String(position.side).toUpperCase() === 'SHORT' ? 'Short' : 'Long',
    entry: Number.isFinite(entry) ? String(entry) : '',
    stop: position.stop != null && position.stop !== '' ? String(position.stop) : '',
    target: position.target != null && position.target !== '' ? String(position.target) : '',
  };
  if (simulation.open === true) {
    return { ...levels, open: true, outcome: 'open', result: 'OPEN', reason: 'OPEN',
      exit: '', percent: null, ambiguous: false, uncertain: false };
  }
  const reason = String(simulation.reason || '').toUpperCase();
  const stopped = reason === 'STOP';
  const targeted = reason === 'TARGET';
  // A bar that covers both levels is booked as a STOP by the replay; keep it a
  // loss even when fees and the spread leave the net on the other side.
  const loss = stopped || (!targeted && Number.isFinite(net) && net < 0);
  const win = targeted || (!loss && Number.isFinite(net) && net > 0);
  return {
    ...levels,
    open: false,
    outcome: stopped ? 'stop' : targeted ? 'target' : loss ? 'stop' : win ? 'target' : 'be',
    result: loss ? 'LOSS' : win ? 'WIN' : 'BE',
    reason: reason || 'CLOSED',
    exit: Number.isFinite(Number(simulation.exitPrice)) ? String(Number(simulation.exitPrice)) : '',
    percent,
    ambiguous: simulation.ambiguous === true,
    uncertain: simulation.uncertain === true,
  };
}
