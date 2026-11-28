import { Col } from '../people/columns';
import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { useClaims } from '../claims/claims';
import type { Claim } from '../claims/claims';
import type { Rate } from '../rates/rates';
import type { Late } from '../sheet/sheet';
import { trimmedSum, useRates } from '../rates/rates';
import { useSheetFloor, useSheetLate, useSheetTerms, useSheetToday } from '../sheet/sheet';
import { personOverdue } from './overdue';
import { useFig } from '../locale/locale';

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
  const fig = useFig();
  const inputs = useOverdueInputs();
  if (!inputs) {
    return (
      <>
        <Col k="overdue-count"><td data-testid="person-overdue-count" /></Col>
        <Col k="overdue-total"><td data-testid="person-overdue-total" /></Col>
      </>
    );
  }
  const o = personOverdue(person, inputs.claims, inputs.rates, inputs.floor, inputs.terms, inputs.today, inputs.late);
  return (
    <>
      <Col k="overdue-count"><td data-testid="person-overdue-count">{o.count}</td></Col>
      <Col k="overdue-total"><td data-testid="person-overdue-total">{fig(o.total)}</td></Col>
    </>
  );
}

/** One person's overdue-total as their row shows it; '' while loading or when there is no person. */
export function usePersonOverdueTotal(person: Person | undefined): string {
  const inputs = useOverdueInputs();
  if (!person || !inputs) return '';
  return personOverdue(person, inputs.claims, inputs.rates, inputs.floor, inputs.terms, inputs.today, inputs.late).total;
}

/**
 * The sheet's overdue figures over everyone (the total less the single highest and lowest person's
 * when three or more people); '' for each while loading.
 */
export function useSheetOverdue(): { count: string; total: string } {
  const inputs = useOverdueInputs();
  const people = usePeople();
  if (!inputs || !people.isSuccess) return { count: '', total: '' };
  return sheetOverdueOf(people.data, inputs);
}

/** A sheet's overdue figures over everyone (see `useSheetOverdue`) from its data as read. */
export function sheetOverdueOf(
  people: Person[],
  inputs: { claims: Claim[]; rates: Rate[]; today: string; floor: string; terms: number; late: Late },
): { count: string; total: string } {
  const each = people.map((p) =>
    personOverdue(p, inputs.claims, inputs.rates, inputs.floor, inputs.terms, inputs.today, inputs.late),
  );
  return { count: String(each.reduce((n, o) => n + o.count, 0)), total: trimmedSum(each.map((o) => o.total)) };
}

function OverdueRollup() {
  const fig = useFig();
  const { count, total } = useSheetOverdue();
  return (
    <section data-testid="rollup-overdue">
      Overdue <strong data-testid="rollup-overdue-count">{count}</strong>{' '}
      totalling <strong data-testid="rollup-overdue-total">{fig(total)}</strong>
    </section>
  );
}

export const contributions = [
  HomeMain.fill({ order: 27, Component: OverdueRollup }),
  PersonColumnHeads.fill({ order: 25, Component: OverdueHeads }),
  PersonColumns.fill({ order: 25, Component: OverdueCells }),
];
