import { HomeMain } from '../../slots/defs/homeMain';
import { usePools } from '../pools/poolsQuery';
import type { Pool } from '../pools/poolsQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { csvField, download } from './csv';

/** The pools as CSV: a header line, then one line per member — pools in the order added, each
 *  pool's members in the order added — with the member's name (a pool member as pool:<name>), its
 *  share and its cut as the pools list shows them (empty when none). Every line ends with a line feed. */
export function poolsCsv(pools: Pool[]): string {
  const lines = [['pool', 'member', 'share', 'cut']];
  for (const p of pools) {
    for (const m of p.members) {
      lines.push([p.name, m.poolId != null ? `pool:${m.name}` : m.name, m.share, m.cut ?? '']);
    }
  }
  return lines.map((l) => l.map(csvField).join(',') + '\n').join('');
}

// The button that downloads the sheet's pools as a CSV file.
function ExportPools() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const pools = usePools(sheetId, user, sheet.isSuccess);

  if (!user || !sheet.data) return null;
  const ready = Boolean(pools.data);

  return (
    <section>
      <button
        type="button"
        data-testid="export-pools"
        disabled={!ready}
        onClick={() => {
          if (!pools.data) return;
          download(`pools-${sheetId}.csv`, poolsCsv(pools.data));
        }}
      >
        Export pools (CSV)
      </button>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 12.2, Component: ExportPools });
