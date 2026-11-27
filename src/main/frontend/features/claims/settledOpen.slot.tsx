import { SheetBody } from '../../slots/defs/sheetBody';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { gradeOn, holdsOf, usePeople, type PersonView } from '../people/usePeople';
import { counts, isOpen, useClaims, type ClaimView } from './useClaims';
import { claimDue, format, hundredths, sumSkippingNa, useLate, useRates, type Late, type RateView } from '../rates/useRates';
import { useSettings } from '../access/useAccess';

/**
 * A person's settled-total and open-total: the dues (as each claim shows them — a settled claim's frozen
 * figure, corrections included) of their SETTLED claims, and of their open (OPEN or PENDING) claims that
 * count (not deferred or retired-and-excluded; held ones count), skipping n/a. Together they make the person's
 * due-total before the cap.
 */
export function settledOpenOf(
  person: PersonView,
  mine: ClaimView[],
  rates: RateView[] | undefined,
  floor: string | undefined,
  late: Late | undefined,
): { settled: string; open: string } {
  const holds = holdsOf([person]);
  const counted = mine.filter((c) => counts(c, holds));
  const dueOf = (c: ClaimView) => claimDue(c, rates, gradeOn(person, c.date), floor, late);
  return {
    settled: sumSkippingNa(counted.filter((c) => c.status === 'SETTLED').map(dueOf)),
    open: sumSkippingNa(counted.filter(isOpen).map(dueOf)),
  };
}

function useSettledOpenInputs(sheetId: string) {
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const settings = useSettings(sheetId);
  return { claims: claims.data ?? [], rates: rates.data, floor: settings.data?.floor, late: useLate(sheetId) };
}

function SettledOpenHead() {
  return (
    <>
      <th>Settled total</th>
      <th>Open total</th>
    </>
  );
}

function PersonSettledOpen({ sheetId, person }: { sheetId: string; user: string; person: PersonView }) {
  const { claims, rates, floor, late } = useSettledOpenInputs(sheetId);
  const { settled, open } = settledOpenOf(person, claims.filter((c) => c.personId === person.id), rates, floor, late);
  return (
    <>
      <td data-testid="person-settled-total">{settled}</td>
      <td data-testid="person-open-total">{open}</td>
    </>
  );
}

/** The sheet's settled-total and open-total: everyone's figure simply added up (not trimmed). */
function SheetSettledOpen({ sheetId }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  const { claims, rates, floor, late } = useSettledOpenInputs(sheetId);
  const each = (people.data ?? []).map((p) => settledOpenOf(p, claims.filter((c) => c.personId === p.id), rates, floor, late));
  const add = (values: string[]) => format(values.reduce((s, v) => s + hundredths(v), 0n));
  return (
    <section data-testid="settled-open-rollup">
      <p>
        Settled total: <strong data-testid="rollup-settled-total">{add(each.map((e) => e.settled))}</strong>
        {' · '}
        Open total: <strong data-testid="rollup-open-total">{add(each.map((e) => e.open))}</strong>
      </p>
    </section>
  );
}

export const contributions = [
  PersonHead.fill({ order: 22, Component: SettledOpenHead }),
  PersonCells.fill({ order: 22, Component: PersonSettledOpen }),
  SheetBody.fill({ order: 26, Component: SheetSettledOpen }),
];
