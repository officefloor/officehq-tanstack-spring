import { useState } from 'react';
import { getJson } from '../../api/http';
import { SheetBody } from '../../slots/defs/sheetBody';
import { csvValue } from '../people/export.slot';

type ExportRow = { sheet: string; name: string; grade: string; dueTotal: string };

/** The tree's people as CSV: a header, then one line per person, each ending in a line feed. */
export function treeCsv(rows: ExportRow[]): string {
  const lines = [['sheet', 'name', 'grade', 'due-total'], ...rows.map((r) => [r.sheet, r.name, r.grade, r.dueTotal])];
  return lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
}

// A button that downloads the people of the whole tree (its topmost ancestor and every sheet under it)
// as a CSV file: this sheet's people first in list order, then the other sheets' by sheet id. Read live
// from the store, outside `/api/sheets/<id>`.
function ExportTree({ sheetId }: { sheetId: string; user: string }) {
  const [busy, setBusy] = useState(false);

  const exportCsv = async () => {
    setBusy(true);
    try {
      const rows = await getJson<ExportRow[]>(`/api/tree-search/${encodeURIComponent(sheetId)}/export`);
      const url = URL.createObjectURL(new Blob([treeCsv(rows)], { type: 'text/csv;charset=utf-8' }));
      const a = document.createElement('a');
      a.href = url;
      a.download = `tree-${sheetId}.csv`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      setTimeout(() => URL.revokeObjectURL(url), 10_000);
    } finally {
      setBusy(false);
    }
  };

  return (
    <section data-testid="export-tree-panel">
      <button type="button" data-testid="export-tree" disabled={busy} onClick={() => void exportCsv()}>
        Export tree people (CSV)
      </button>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 11.85, Component: ExportTree });
