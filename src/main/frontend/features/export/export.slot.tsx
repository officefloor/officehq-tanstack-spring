import { getText } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useClaims } from '../claims/claims';
import { gradeOn, usePeople } from '../people/people';
import { claimDue, showDue, useCap, useFloor, useRateOn } from '../rates/rates';
import { periodOf, usePeriods } from '../periods/periods';
import { withLate } from '../terms/terms';
import { personDue } from '../rates/rates.slot';
import { useSheetToday } from '../sheet/sheetToday';
import { useLate } from '../terms/terms';
import { usePools } from '../pools/pools';
import { personCarriedShown, personPeriodShown } from '../periods/periods.slot';

/** A CSV field: wrapped in double quotes (inner quotes doubled) when it holds a comma, a quote or a line break. */
export function csvField(value: string): string {
  return /[",\r\n]/.test(value) ? `"${value.replace(/"/g, '""')}"` : value;
}

/** Lines of fields as CSV, each line ending with a line feed. */
export function toCsv(rows: string[][]): string {
  return rows.map((r) => r.map(csvField).join(',') + '\n').join('');
}

/** Has the browser download CSV text as a file of the given name. */
export function saveCsv(csv: string, name: string): void {
  const blob = new Blob([csv], { type: 'text/csv;charset=utf-8' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = name;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

/**
 * Downloads the sheet's people as CSV: name, the grade in force on the sheet's today, the
 * retired-from date (blank when not retired) and the due-total as the list shows it — every
 * person in list order, retired people included.
 */
function ExportPeople({ sheetId, user }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const rate = useRateOn(sheetId);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  const cap = useCap(sheetId);

  const periods = usePeriods(sheetId);
  const pools = usePools(sheetId);

  const save = saveCsv;

  /** Every claim as its row shows it: people in list order (retired included), each person's
   *  claims oldest first (the list shows them newest first). */
  const downloadClaims = () => {
    const rows = [['person', 'number', 'date', 'amount', 'due', 'status', 'period']];
    for (const p of people.data ?? []) {
      const mine = (claims.data ?? []).filter((c) => c.personId === p.id).reverse();
      for (const c of mine) {
        rows.push([
          p.name,
          c.number ?? '',
          c.date,
          c.amount,
          showDue(withLate(c, claimDue(c, p, rate, late.roundsBy), late, floor)),
          c.status,
          periodOf(periods.data ?? [], c.dueBy)?.name ?? '',
        ]);
      }
    }
    save(toCsv(rows), `claims-${sheetId}.csv`);
  };

  const download = () => {
    const rows = [['name', 'grade', 'retired-from', 'due-total']];
    for (const p of people.data ?? []) {
      rows.push([
        p.name,
        today ? gradeOn(p, today) : p.grade,
        p.retiredFrom ?? '',
        showDue(personDue(p, claims.data ?? [], rate, today, floor, late, cap, people.data ?? [])),
      ]);
    }
    save(toCsv(rows), `people-${sheetId}.csv`);
  };

  /** Every pool member: pools in the order added, members in the order added, a pool member as
   *  pool:<name>, the cut as the pool shows it (blank when none). Re-read so the cuts are current. */
  const downloadPools = async () => {
    const { data } = await pools.refetch();
    const rows = [['pool', 'member', 'share', 'cut']];
    for (const p of [...(data ?? [])].sort((a, b) => a.added - b.added)) {
      for (const m of p.members) {
        rows.push([p.name, m.pool !== null ? `pool:${m.pool}` : m.name, m.share, m.cut ?? '']);
      }
    }
    save(toCsv(rows), `pools-${sheetId}.csv`);
  };

  /** Every person's figure and carried figure per period, as the person rows show them: people in
   *  list order (retired included), periods in the order added. */
  const downloadPeriods = () => {
    const all = periods.data ?? [];
    const added = [...all].sort((a, b) => a.id - b.id);
    const rows = [['person', 'period', 'figure', 'carried']];
    for (const p of people.data ?? []) {
      for (const period of added) {
        rows.push([
          p.name,
          period.name,
          personPeriodShown(period, p, claims.data ?? [], rate, floor, late),
          personCarriedShown(period, all, p, claims.data ?? [], rate, floor, late),
        ]);
      }
    }
    save(toCsv(rows), `periods-${sheetId}.csv`);
  };

  /** The people of the whole tree (the sheet, its ancestors and all their descendants), as the
   *  server builds it from the store: this sheet first in list order, then the other sheets by id. */
  const downloadTree = async () => {
    save(await getText(`/api/sheets/${encodeURIComponent(sheetId)}/tree-export`), `tree-${sheetId}.csv`);
  };

  return (
    <section data-testid="export-panel">
      <button type="button" data-testid="export-people" onClick={download} disabled={!people.data}>
        Export people (CSV)
      </button>{' '}
      <button type="button" data-testid="export-claims" onClick={downloadClaims} disabled={!people.data || !claims.data}>
        Export claims (CSV)
      </button>{' '}
      <button type="button" data-testid="export-pools" onClick={() => void downloadPools()}>
        Export pools (CSV)
      </button>{' '}
      <button
        type="button"
        data-testid="export-periods"
        onClick={downloadPeriods}
        disabled={!people.data || !claims.data || !periods.data}
      >
        Export period figures (CSV)
      </button>{' '}
      <button type="button" data-testid="export-tree" onClick={() => void downloadTree()}>
        Export tree people (CSV)
      </button>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 11, Component: ExportPeople });
