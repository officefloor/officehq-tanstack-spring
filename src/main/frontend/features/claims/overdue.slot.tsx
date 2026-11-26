import { SheetBody } from '../../slots/defs/sheetBody';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { gradeOn, usePeople, type PersonView } from '../people/usePeople';
import { counts, useClaims, type ClaimView } from './useClaims';
import { claimDue, sumSkippingNa, useLate, useRates, type Late, type RateView } from '../rates/useRates';
import { useSheetToday } from '../sheet/useSheet';
import { useSettings } from '../access/useAccess';
import { DEFAULT_TERMS, isOverdue } from './overdue';

/**
 * A person's overdue claims that count (open: OPEN or PENDING, person not on hold): how many, and their dues added
 * up (each as the claim shows it, late charge included), skipping those with no due (n/a).
 */
function overdueOf(
  person: PersonView,
  mine: ClaimView[],
  rates: RateView[] | undefined,
  terms: number,
  today: string,
  floor: string | undefined,
  late: Late | undefined,
): { count: number; total: string } {
  const held = person.held ? new Set([person.id]) : undefined;
  const overdue = mine.filter((c) => counts(c, held) && isOverdue(c, terms, today));
  return { count: overdue.length, total: sumSkippingNa(overdue.map((c) => claimDue(c, rates, gradeOn(person, c.date), floor, late))) };
}

function useOverdueInputs(sheetId: string) {
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const today = useSheetToday(sheetId);
  const settings = useSettings(sheetId);
  return {
    claims: claims.data ?? [],
    rates: rates.data,
    today,
    terms: settings.data?.terms ?? DEFAULT_TERMS,
    floor: settings.data?.floor,
    late: useLate(sheetId),
  };
}

function OverdueHead() {
  return (
    <>
      <th>Overdue</th>
      <th>Overdue total</th>
    </>
  );
}

function PersonOverdue({ sheetId, person }: { sheetId: string; user: string; person: PersonView }) {
  const { claims, rates, today, terms, floor, late } = useOverdueInputs(sheetId);
  const mine = claims.filter((c) => c.personId === person.id);
  const { count, total } = overdueOf(person, mine, rates, terms, today, floor, late);
  return (
    <>
      <td data-testid="person-overdue-count">{count}</td>
      <td data-testid="person-overdue-total">{total}</td>
    </>
  );
}

// The sheet's overdue count and overdue-total: everyone's added up.
function OverdueTotal({ sheetId }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  const { claims, rates, today, terms, floor, late } = useOverdueInputs(sheetId);
  const each = (people.data ?? []).map((p) =>
    overdueOf(p, claims.filter((c) => c.personId === p.id), rates, terms, today, floor, late),
  );
  return (
    <section data-testid="overdue-rollup">
      <p>
        Overdue: <strong data-testid="rollup-overdue-count">{each.reduce((n, o) => n + o.count, 0)}</strong>
        {' · '}
        Overdue total: <strong data-testid="rollup-overdue-total">{sumSkippingNa(each.map((o) => o.total))}</strong>
      </p>
    </section>
  );
}

export const contributions = [
  PersonHead.fill({ order: 25, Component: OverdueHead }),
  PersonCells.fill({ order: 25, Component: PersonOverdue }),
  SheetBody.fill({ order: 27, Component: OverdueTotal }),
];
