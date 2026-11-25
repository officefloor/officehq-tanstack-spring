import { useState } from 'react';
import { HomeMain } from '../../slots/defs/homeMain';
import { downloadCsv } from '../../api/csv';
import { useCurrentUser } from '../session/session';
import { treeLines } from './treeexport';

// Downloads the people of the whole tree (this sheet, its ancestors and its descendants) as a CSV
// file, each with the sheet they are on, their grade and their due-total as that sheet shows them.
function TreeExport({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const [busy, setBusy] = useState(false);
  const run = async () => {
    if (busy) return;
    setBusy(true);
    try {
      downloadCsv(await treeLines(sheetId, user), `tree-${sheetId}.csv`);
    } finally {
      setBusy(false);
    }
  };
  return (
    <section data-testid="tree-export">
      <button type="button" data-testid="export-tree" onClick={run} disabled={busy}>
        Export tree people
      </button>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 10.7, Component: TreeExport });
