import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { isOpen, useClaims } from '../claims/claims';
import type { Claim } from '../claims/claims';
import { NA, sumKnown, trimmedSum, useRateByGrade, useRates } from '../rates/rates';
import type { Rate } from '../rates/rates';
import { useSheetFloor, useSheetLate, useSheetToday } from '../sheet/sheet';
import type { Late } from '../sheet/sheet';
import { personDueSum, personFigures } from '../rates/rates.slot';
import { useFig } from '../locale/locale';

// Settled and open totals: each person's due-total split by status — the due of their SETTLED claims
// that count (at their frozen figures, corrections included) and of their OPEN and PENDING claims that
// count (held, deferred or retired-and-excluded claims are left out as from the due-total). The two
// add up to the person's due-total before the cap (both 0.00 when it is n/a: it adds nothing). The sheet's are everyone's
// figures added up and trimmed: less the single highest and lowest person's figure when three or more
// people have one.

export type Split = { settled: string; open: string };

/** A person's settled-total and open-total (of the claims `include` keeps; all by default). */
export function personSplit(
  person: Person,
  claims: Claim[],
  rates: Rate[],
  byGrade: Map<string, string>,
  floor: string,
  late: Late,
  include: (c: Claim) => boolean = () => true,
): Split {
  if (personDueSum(person, claims, rates, byGrade, floor, late) === NA) return { settled: '0.00', open: '0.00' };
  // their own claims at what they keep of them, and their parts of claims shared with them
  const mine = personFigures(person, claims, rates, floor, late).filter((f) => include(f.claim));
  return {
    settled: sumKnown(mine.filter((f) => f.claim.status === 'SETTLED').map((f) => f.due)),
    open: sumKnown(mine.filter((f) => isOpen(f.claim.status)).map((f) => f.due)),
  };
}

function useSplitInputs() {
  const claims = useClaims();
  const rates = useRates();
  const byGrade = useRateByGrade();
  const today = useSheetToday();
  const floor = useSheetFloor();
  const late = useSheetLate();
  if (!claims.isSuccess || !rates.isSuccess || !today || !floor || !late) return null;
  return { claims: claims.data, rates: rates.data, byGrade, floor, late };
}

function SplitHeads() {
  return (
    <>
      <th>Settled</th>
      <th>Open</th>
    </>
  );
}

function SplitCells({ person }: { person: Person }) {
  const fig = useFig();
  const i = useSplitInputs();
  const s = i ? personSplit(person, i.claims, i.rates, i.byGrade, i.floor, i.late) : { settled: '', open: '' };
  return (
    <>
      <td data-testid="person-settled-total">{fig(s.settled)}</td>
      <td data-testid="person-open-total">{fig(s.open)}</td>
    </>
  );
}

function SplitRollup() {
  const fig = useFig();
  const i = useSplitInputs();
  const people = usePeople();
  let settled = '';
  let open = '';
  if (i && people.isSuccess) {
    const each = people.data.map((p) => personSplit(p, i.claims, i.rates, i.byGrade, i.floor, i.late));
    settled = trimmedSum(each.map((s) => s.settled));
    open = trimmedSum(each.map((s) => s.open));
  }
  return (
    <section data-testid="rollup-settled-open">
      Settled total <strong data-testid="rollup-settled-total">{fig(settled)}</strong>{' '}
      Open total <strong data-testid="rollup-open-total">{fig(open)}</strong>
    </section>
  );
}

export const contributions = [
  HomeMain.fill({ order: 26, Component: SplitRollup }),
  PersonColumnHeads.fill({ order: 21.5, Component: SplitHeads }),
  PersonColumns.fill({ order: 21.5, Component: SplitCells }),
];
