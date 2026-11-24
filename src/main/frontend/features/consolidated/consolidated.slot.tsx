import { HomeMain } from '../../slots/defs/homeMain';
import { usePeople } from '../people/people';
import { fromCents } from '../rates/rates';
import { useSheetTotals } from '../claims/totals';
import { useDescendantFigures } from './consolidated';

// The consolidated figures over the sheet and all its descendants: the number of people, and the
// due- and overdue-totals, each sheet's as that sheet shows it (its header), added up. A sheet
// with no children shows its own figures.
function Consolidated({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  const own = useSheetTotals(sheetId);
  const descendants = useDescendantFigures(sheetId).data;
  const all = descendants === undefined ? undefined : [
    { peopleCount: people.length, dueCents: own.dueCents, overdueCents: own.overdueCents },
    ...descendants,
  ];
  const sum = (f: (x: { peopleCount: number; dueCents: bigint; overdueCents: bigint }) => bigint) =>
    all === undefined ? undefined : all.reduce((a, x) => a + f(x), 0n);
  const count = sum((x) => BigInt(x.peopleCount));
  const due = sum((x) => x.dueCents);
  const late = sum((x) => x.overdueCents);
  return (
    <section data-testid="consolidated">
      Consolidated (this sheet and its descendants): people{' '}
      <strong data-testid="consolidated-people-count">{count === undefined ? '' : count.toString()}</strong>
      {' · '}Due: <strong data-testid="consolidated-due-total">{due === undefined ? '' : fromCents(due)}</strong>
      {' · '}Overdue: <strong data-testid="consolidated-overdue-total">{late === undefined ? '' : fromCents(late)}</strong>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 0.5, Component: Consolidated });
