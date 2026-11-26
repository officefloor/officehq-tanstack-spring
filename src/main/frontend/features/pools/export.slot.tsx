import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { SheetBody } from '../../slots/defs/sheetBody';
import { csvValue } from '../people/export.slot';
import { poolsKey, type PoolView } from './usePools';

/**
 * The pools as CSV: a header, then one line per member — pools in the order they were added (by id), then
 * the crews' pools (a negative id: minus the crew's) in the order the crews were added; each pool's members
 * in the order they were added — with a pool member as pool:<name> and the cut as the pool shows it (empty when none). Quoted and ended like the people export.
 */
export function poolsCsv(pools: PoolView[]): string {
  const lines = [['pool', 'member', 'share', 'cut']];
  const order = (id: number) => (id < 0 ? [1, -id] : [0, id]);
  const byAdded = (a: PoolView, b: PoolView) => {
    const [ka, kb] = [order(a.id), order(b.id)];
    return ka[0] - kb[0] || ka[1] - kb[1];
  };
  for (const p of [...pools].sort(byAdded)) {
    for (const m of p.members) {
      lines.push([p.name, m.memberPool !== null ? `pool:${m.name}` : m.name, m.share, m.cut ?? '']);
    }
  }
  return lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
}

// A button that downloads the pools as a CSV file. The sheet is re-read from the store first, so the file
// holds what the screen shows once it is up to date.
function ExportPools({ sheetId }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [busy, setBusy] = useState(false);

  const exportCsv = async () => {
    setBusy(true);
    try {
      await queryClient.refetchQueries({ queryKey: ['sheet', sheetId], type: 'active' });
      const csv = poolsCsv(queryClient.getQueryData<PoolView[]>(poolsKey(sheetId)) ?? []);
      const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
      const a = document.createElement('a');
      a.href = url;
      a.download = `pools-${sheetId}.csv`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      setTimeout(() => URL.revokeObjectURL(url), 10_000);
    } finally {
      setBusy(false);
    }
  };

  return (
    <section data-testid="export-pools-panel">
      <button type="button" data-testid="export-pools" disabled={busy} onClick={() => void exportCsv()}>
        Export pools (CSV)
      </button>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 7.85, Component: ExportPools });
