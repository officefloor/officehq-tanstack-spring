import { useQueryClient } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { HomePage } from '../../slots/defs/homePage';
import { csvValue } from '../people/export.slot';
import { poolsKey, type Pool } from './pools';

// Downloads the pools as a CSV file: a header line, then one line per member — pools in the order added, members in
// the order added — a pool member written as pool:<name>, and the cut as the pool list shows it (empty when none).
// The pools are re-read from the store when the button is pressed, so the file matches what the store holds now.
function ExportPools({ sheet }: { sheet: string }) {
  const qc = useQueryClient();

  const download = async () => {
    const pools = await qc.fetchQuery({
      queryKey: poolsKey(sheet),
      queryFn: () => getJson<Pool[]>(`/api/sheets/${encodeURIComponent(sheet)}/pools`),
      staleTime: 0,
    });
    const lines = ['pool,member,share,cut'];
    for (const pool of pools) {
      for (const m of pool.members) {
        const member = m.pool != null ? `pool:${m.name}` : m.name;
        lines.push([pool.name, member, m.share, m.cut ?? ''].map(csvValue).join(','));
      }
    }
    const blob = new Blob([lines.map((l) => l + '\n').join('')], { type: 'text/csv;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `pools-${sheet}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  return (
    <p>
      <button type="button" data-testid="export-pools" onClick={() => void download()}>
        Export pools (CSV)
      </button>
    </p>
  );
}

export const contribution = HomePage.fill({ order: 21.6, Component: ExportPools });
