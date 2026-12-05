import { useState } from 'react';
import { getJson } from '../../api/http';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { csvField, download } from './csv';

/** A person of the tree: their sheet, name, grade in force on that sheet's today and due-total as
 *  that sheet shows it. */
type TreePerson = { sheetId: string; name: string; dueTotal: string; grade: string | null };

function fetchTreePeople(sheetId: string, user: string): Promise<TreePerson[]> {
  return getJson<TreePerson[]>(`/api/sheets/${encodeURIComponent(sheetId)}/tree-people`, user);
}

/** The tree's people as CSV: a header line, then one line per person — this sheet's first in list
 *  order, then the other sheets' of its tree by sheet id. Every line ends with a line feed. */
export function treeCsv(people: TreePerson[]): string {
  const lines = [['sheet', 'name', 'grade', 'due-total']];
  for (const p of people) lines.push([p.sheetId, p.name, p.grade ?? '', p.dueTotal]);
  return lines.map((l) => l.map(csvField).join(',') + '\n').join('');
}

// The button that downloads the people of the whole tree as a CSV file, read fresh from the store.
function ExportTree() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const [busy, setBusy] = useState(false);

  if (!user || !sheet.data) return null;

  return (
    <section>
      <button
        type="button"
        data-testid="export-tree"
        disabled={busy}
        onClick={async () => {
          setBusy(true);
          try {
            download(`tree-${sheetId}.csv`, treeCsv(await fetchTreePeople(sheetId, user)));
          } finally {
            setBusy(false);
          }
        }}
      >
        Export tree people (CSV)
      </button>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 12.4, Component: ExportTree });
