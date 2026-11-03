/** Validate table spans received from the phone; malformed spans are ignored. */
export function tableLayout(table, cols, rows) {
  const merges = (Array.isArray(table.merges) ? table.merges : []).filter((m) => m &&
    [m.startColumn, m.startRow, m.endColumn, m.endRow].every(Number.isInteger) &&
    m.startColumn >= 0 && m.startRow >= 0 && m.endColumn >= m.startColumn && m.endRow >= m.startRow &&
    m.endColumn < cols && m.endRow < rows);
  return {
    anchor: (c, r) => merges.find((m) => m.startColumn === c && m.startRow === r),
    covered: (c, r) => merges.some((m) => c >= m.startColumn && c <= m.endColumn && r >= m.startRow && r <= m.endRow && (c !== m.startColumn || r !== m.startRow)),
    hideVertical: (c, r) => merges.some((m) => c > m.startColumn && c <= m.endColumn && r >= m.startRow && r <= m.endRow),
    hideHorizontal: (c, r) => merges.some((m) => r > m.startRow && r <= m.endRow && c >= m.startColumn && c <= m.endColumn),
  };
}
