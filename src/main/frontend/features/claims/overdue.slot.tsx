import { SheetBody } from '../../slots/defs/sheetBody';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { useColumnShown } from '../people/columns';
import { gradeOn, holdsOf, usePeople, type PersonView } from '../people/usePeople';
import { counts, useClaims, type ClaimView } from './useClaims';
import { claimDue, sumSkippingNa, sumTrimmed, useLate, useRates, type Late, type RateView } from '../rates/useRates';
import { useSheetToday } from '../sheet/useSheet';
import { useSettings } from '../access/useAccess';
import { isOverdue } from './overdue';

/**
 * A person's overdue claims that count (open: OPEN or PENDING, person not on hold): how many, and their dues added
 * up (each as the claim shows it, late charge included), skipping those with no due (n/a).
 */
export function overdueOf(
  person: PersonView,
  mine: ClaimView[],
  rates: RateView[] | undefined,
  today: string,
  floor: string | undefined,
  late: Late | undefined,
): { count: number; total: string } {
  const holds = holdsOf([person]);
  const overdue = mine.filter((c) => counts(c, holds) && isOverdue(c, today, gradeOn(person, c.date), late?.history));
  return { count: overdue.length, total: sumSkippingNa(overdue.map((c) => claimDue(c, rates, gradeOn(person, c.date), floor, late))) };
}

export function useOverdueInputs(sheetId: string) {
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const today = useSheetToday(sheetId);
  const settings = useSettings(sheetId);
  return {
    claims: claims.data ?? [],
    rates: rates.data,
    today,
    floor: settings.data?.floor,
    late: useLate(sheetId),
  };
}

function OverdueHead({ user }: { sheetId: string; user: string }) {
  const showCount = useColumnShown(user, 'overdue-count');
  const showTotal = useColumnShown(user, 'overdue-total');
  return (
    <>
      {showCount && <th>Overdue</th>}
      {showTotal && <th>Overdue total</th>}
    </>
  );
}

function PersonOverdue({ sheetId, user, person }: { sheetId: string; user: string; person: PersonView }) {
  const showCount = useColumnShown(user, 'overdue-count');
  const showTotal = useColumnShown(user, 'overdue-total');
  const { claims, rates, today, floor, late } = useOverdueInputs(sheetId);
  const mine = claims.filter((c) => c.personId === person.id);
  const { count, total } = overdueOf(person, mine, rates, today, floor, late);
  return (
    <>
      {showCount && <td data-testid="person-overdue-count">{count}</td>}
      {showTotal && <td data-testid="person-overdue-total">{total}</td>}
    </>
  );
}

/** One person's overdue-total, as their row shows it; undefined when there is no person. */
export function usePersonOverdueTotal(sheetId: string, person: PersonView | undefined): string | undefined {
  const { claims, rates, today, floor, late } = useOverdueInputs(sheetId);
  if (!person) return undefined;
  return overdueOf(person, claims.filter((c) => c.personId === person.id), rates, today, floor, late).total;
}

/** The sheet's overdue count and overdue-total: everyone's added up (the total trimmed, see sumTrimmed). */
export function useSheetOverdue(sheetId: string): { count: number; total: string } {
  const people = usePeople(sheetId);
  const { claims, rates, today, floor, late } = useOverdueInputs(sheetId);
  const each = (people.data ?? []).map((p) =>
    overdueOf(p, claims.filter((c) => c.personId === p.id), rates, today, floor, late),
  );
  return { count: each.reduce((n, o) => n + o.count, 0), total: sumTrimmed(each.map((o) => o.total)) };
}

function OverdueTotal({ sheetId }: { sheetId: string; user: string }) {
  const { count, total } = useSheetOverdue(sheetId);
  return (
    <section data-testid="overdue-rollup">
      <p>
        Overdue: <strong data-testid="rollup-overdue-count">{count}</strong>
        {' · '}
        Overdue total: <strong data-testid="rollup-overdue-total">{total}</strong>
      </p>
    </section>
  );
}

export const contributions = [
  PersonHead.fill({ order: 25, Component: OverdueHead }),
  PersonCells.fill({ order: 25, Component: PersonOverdue }),
  SheetBody.fill({ order: 27, Component: OverdueTotal }),
];
