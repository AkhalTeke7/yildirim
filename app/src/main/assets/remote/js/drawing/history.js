/** Bounded drawing history. Snapshots are detached so later edits cannot mutate them. */
export class DrawingHistory {
  constructor(limit = 100) { this.limit = limit; this.clear(); }
  clear() { this.undoStack = []; this.redoStack = []; }
  record(drawings) {
    this.undoStack.push(JSON.stringify(drawings));
    if (this.undoStack.length > this.limit) this.undoStack.shift();
    this.redoStack = [];
  }
  undo(current) {
    if (!this.undoStack.length) return null;
    this.redoStack.push(JSON.stringify(current));
    return JSON.parse(this.undoStack.pop());
  }
  redo(current) {
    if (!this.redoStack.length) return null;
    this.undoStack.push(JSON.stringify(current));
    return JSON.parse(this.redoStack.pop());
  }
}

/** Ignore server-only labels and absent optional fields when comparing an echo. */
export function sameDrawings(a, b) {
  const canonical = list => list.map(d => ({
    id: d.id, tool: d.tool, t1: d.t1, p1: d.p1, t2: d.t2, p2: d.p2,
    note: d.note || '', notePosition: d.notePosition || 'top-left',
    noteStyle: d.noteStyle ? [d.noteStyle.fontFamily, d.noteStyle.fontSize, d.noteStyle.fontWeight, d.noteStyle.fontStyle, d.noteStyle.color || null] : null,
    color: d.color?.toLowerCase() || null,
    width: d.width ?? null, fillColor: d.fillColor?.toLowerCase() || null,
    fillOpacity: d.fillOpacity ?? null, stopPrice: d.stopPrice ?? null, locked: !!d.locked, groupId: d.groupId || '', points: d.points || null,
  }));
  return JSON.stringify(canonical(a)) === JSON.stringify(canonical(b));
}
