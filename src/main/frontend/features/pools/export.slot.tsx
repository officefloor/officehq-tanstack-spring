import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { getJson } from '../../api/http';
import { SheetBody } from '../../slots/defs/sheetBody';
import { csvField } from '../people/export.slot';
import type { Pool } from './pools';

/** The pools as CSV: a header line, then one line per member, pools in the order added and members
 *  in the order added; a pool that is a member shows as pool:<name>, the cut as shown (empty when
 *  none). Every line ends with a line feed. */
export function poolsCsv(pools: Pool[]): string {
  const lines = [['pool', 'member', 'share', 'cut']];
  for (const pool of pools) {
    for (const m of pool.members) {
      lines.push([pool.name, m.memberPool !== null ? `pool:${m.name}` : m.name, m.share, m.cut]);
    }
  }
  return lines.map((l) => l.map(csvField).join(',') + '\n').join('');
}

/** The button that downloads the sheet's pools as a CSV file, read fresh from the store. */
function ExportPools({ sheet }: { sheet: string }) {
  const client = useQueryClient();
  const [busy, setBusy] = useState(false);
  const [failed, setFailed] = useState(false);
  const download = async () => {
    setBusy(true);
    setFailed(false);
    try {
      const pools = await getJson<Pool[]>(`/api/sheets/${encodeURIComponent(sheet)}/pools`);
      client.setQueryData(['pools', sheet], pools);
      const url = URL.createObjectURL(new Blob([poolsCsv(pools)], { type: 'text/csv;charset=utf-8' }));
      const a = document.createElement('a');
      a.href = url;
      a.download = `pools-${sheet}.csv`;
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
      <button type="button" data-testid="export-pools" disabled={busy} onClick={download}>
        Export pools (CSV)
      </button>
      {failed && <p data-testid="export-pools-error">Could not export the pools.</p>}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 5.9, Component: ExportPools });
