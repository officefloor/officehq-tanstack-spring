import { useState } from 'react';
import { HomeMain } from '../../slots/defs/homeMain';
import { downloadCsv } from '../../api/csv';
import { useCurrentUser } from '../session/session';
import { policyLines } from './policyexport';

// Downloads the sheet's policy versions as a CSV file: each with its claims' count and the due of
// those that count, added up.
function PolicyExport({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const [busy, setBusy] = useState(false);
  const run = async () => {
    if (busy) return;
    setBusy(true);
    try {
      downloadCsv(await policyLines(sheetId, user), `policy-${sheetId}.csv`);
    } finally {
      setBusy(false);
    }
  };
  return (
    <section data-testid="policy-export">
      <button type="button" data-testid="export-policy" onClick={run} disabled={busy}>
        Export policy versions
      </button>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 7.1, Component: PolicyExport });
