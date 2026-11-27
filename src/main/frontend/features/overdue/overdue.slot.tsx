import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { useClaims } from '../claims/claims';
import { trimmedSum, useRates } from '../rates/rates';
import { useSheetFloor, useSheetLate, useSheetTerms, useSheetToday } from '../sheet/sheet';
import { personOverdue } from './overdue';

// Overdue: a claim is overdue when it is OPEN and its due-by (its date plus the sheet's terms) is
// before the sheet's today. Each person shows how many of their claims that count are overdue and
// those claims' due added up; the sheet shows the same over everyone.

function useOverdueInputs() {
  const claims = useClaims();
  const rates = useRates();
  const today = useSheetToday();
  const floor = useSheetFloor();
  const terms = useSheetTerms();
  const late = useSheetLate();
  if (!claims.isSuccess || !rates.isSuccess || !today || !floor || terms === undefined || !late) return null;
  return { claims: claims.data, rates: rates.data, today, floor, terms, late };
}

function OverdueHeads() {
  return (
    <>
      <th>Overdue</th>
      <th>Overdue due</th>
    </>
  );
}

function OverdueCells({ person }: { person: Person }) {
  const inputs = useOverdueInputs();
  if (!inputs) {
    return (
      <>
        <td data-testid="person-overdue-count" />
        <td data-testid="person-overdue-total" />
      </>
    );
  }
  const o = personOverdue(person, inputs.claims, inputs.rates, inputs.floor, inputs.terms, inputs.today, inputs.late);
  return (
    <>
      <td data-testid="person-overdue-count">{o.count}</td>
      <td data-testid="person-overdue-total">{o.total}</td>
    </>
  );
}

/**
 * The sheet's overdue figures over everyone (the total less the single highest and lowest person's
 * when three or more people); '' for each while loading.
 */
export function useSheetOverdue(): { count: string; total: string } {
  const inputs = useOverdueInputs();
  const people = usePeople();
  if (!inputs || !people.isSuccess) return { count: '', total: '' };
  const each = people.data.map((p) =>
    personOverdue(p, inputs.claims, inputs.rates, inputs.floor, inputs.terms, inputs.today, inputs.late),
  );
  return { count: String(each.reduce((n, o) => n + o.count, 0)), total: trimmedSum(each.map((o) => o.total)) };
}

function OverdueRollup() {
  const { count, total } = useSheetOverdue();
  return (
    <section data-testid="rollup-overdue">
      Overdue <strong data-testid="rollup-overdue-count">{count}</strong>{' '}
      totalling <strong data-testid="rollup-overdue-total">{total}</strong>
    </section>
  );
}

export const contributions = [
  HomeMain.fill({ order: 27, Component: OverdueRollup }),
  PersonColumnHeads.fill({ order: 25, Component: OverdueHeads }),
  PersonColumns.fill({ order: 25, Component: OverdueCells }),
];
