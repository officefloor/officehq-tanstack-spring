import { SheetBody } from '../../slots/defs/sheetBody';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { usePeople, type PersonView } from '../people/usePeople';
import { isOpen, useClaims, type ClaimView } from './useClaims';
import { format, hundredths, personFigures, sumSkippingNa, useLate, useRates, type Late, type RateView, type Sharing } from '../rates/useRates';
import { useSettings } from '../access/useAccess';

/**
 * A person's settled-total and open-total: the dues (as each claim shows them — a settled claim's frozen
 * figure, corrections included) of their SETTLED claims, and of their open (OPEN or PENDING) claims that
 * count (not deferred or retired-and-excluded; held ones count), skipping n/a — a shared claim's due less
 * its holders' parts, and for a holder their part of it (see personFigures; none without `sharing`).
 * Together they make the person's due-total before the cap.
 */
export function settledOpenOf(
  person: PersonView,
  mine: ClaimView[],
  rates: RateView[] | undefined,
  floor: string | undefined,
  late: Late | undefined,
  sharing?: Sharing,
): { settled: string; open: string } {
  const figures = personFigures(person, mine, rates, floor, late, sharing);
  return {
    settled: sumSkippingNa(figures.filter((f) => f.claim.status === 'SETTLED').map((f) => f.due)),
    open: sumSkippingNa(figures.filter((f) => isOpen(f.claim)).map((f) => f.due)),
  };
}

function useSettledOpenInputs(sheetId: string) {
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const settings = useSettings(sheetId);
  const people = usePeople(sheetId);
  const sharing: Sharing = { claims: claims.data ?? [], people: people.data ?? [] };
  return { claims: claims.data ?? [], rates: rates.data, floor: settings.data?.floor, late: useLate(sheetId), sharing };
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
  const { claims, rates, floor, late, sharing } = useSettledOpenInputs(sheetId);
  const { settled, open } = settledOpenOf(person, claims.filter((c) => c.personId === person.id), rates, floor, late, sharing);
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
  const { claims, rates, floor, late, sharing } = useSettledOpenInputs(sheetId);
  const each = (people.data ?? []).map((p) => settledOpenOf(p, claims.filter((c) => c.personId === p.id), rates, floor, late, sharing));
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
