import { useQueryClient } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import type { Pool } from './usePools';
import { poolsKey } from './usePools';

/** One CSV value: wrapped in double quotes (inner quotes doubled) when it holds a comma, quote or line break. */
function csvValue(value: string): string {
  return /[",\r\n]/.test(value) ? `"${value.replace(/"/g, '""')}"` : value;
}

/**
 * Downloads the pools as CSV: a header `pool,member,share,cut`, then one line per member — pools in
 * the order added, members in the order added — a pool member as `pool:<name>`, and the cut as the
 * pool's row shows it (empty when none). The pools are re-read from the store when pressed.
 */
export function ExportPools({ sheetId }: { sheetId: string }) {
  const queryClient = useQueryClient();

  const download = async () => {
    const pools = await queryClient.fetchQuery({
      queryKey: poolsKey(sheetId),
      queryFn: () => getJson<Pool[]>(`/api/sheets/${encodeURIComponent(sheetId)}/pools`),
      staleTime: 0,
    });
    const lines = [['pool', 'member', 'share', 'cut']];
    for (const p of pools) {
      for (const m of p.members) {
        lines.push([p.name, m.poolName === null ? m.name : `pool:${m.poolName}`, m.share, m.cut ?? '']);
      }
    }
    const text = lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
    const url = URL.createObjectURL(new Blob([text], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = `pools-${sheetId}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  return (
    <button type="button" data-testid="export-pools" onClick={() => void download()}>
      Export pools CSV
    </button>
  );
}
