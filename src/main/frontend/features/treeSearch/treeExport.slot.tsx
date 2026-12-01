import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { getJson } from '../../api/http';
import { csvField } from '../people/export.slot';
import type { Found } from './treeSearch';

/** The tree's people as CSV: a header line, then one line per person — this sheet's in list order,
 *  then the other sheets' of the tree by sheet id — with the grade in force on their sheet's today
 *  and their due-total as their sheet shows it. Every line ends with a line feed. */
export function treeCsv(found: Found[]): string {
  const lines = [['sheet', 'name', 'grade', 'due-total'], ...found.map((f) => [f.sheet, f.name, f.grade ?? '', f.dueTotal])];
  return lines.map((l) => l.map(csvField).join(',') + '\n').join('');
}

/** The button that downloads the people of the sheet's whole tree as a CSV file, re-read from the store on every press. */
function ExportTree({ sheet }: { sheet: string }) {
  const [busy, setBusy] = useState(false);
  const [failed, setFailed] = useState(false);
  const download = async () => {
    setBusy(true);
    setFailed(false);
    try {
      const found = await getJson<Found[]>(`/api/sheets/${encodeURIComponent(sheet)}/tree-search?q=`);
      const url = URL.createObjectURL(new Blob([treeCsv(found)], { type: 'text/csv;charset=utf-8' }));
      const a = document.createElement('a');
      a.href = url;
      a.download = `tree-${sheet}.csv`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch {
      setFailed(true);
    } finally {
      setBusy(false);
    }
  };
  return (
    <section>
      <button type="button" data-testid="export-tree" disabled={busy} onClick={() => void download()}>
        Export tree people (CSV)
      </button>
      {failed && <p data-testid="export-tree-error">Could not export the tree.</p>}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 39.5, Component: ExportTree });
