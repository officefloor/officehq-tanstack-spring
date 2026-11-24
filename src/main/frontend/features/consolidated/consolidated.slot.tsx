import { Fig } from '../locale/locale';
import { HomeMain } from '../../slots/defs/homeMain';
import { fromCents } from '../rates/rates';
import { useConsolidatedFigures } from './consolidated';
import type { Figures } from './consolidated';

// The consolidated figures over the sheet and all its descendants: the number of people, and the
// due- and overdue-totals, each sheet's as that sheet shows it (its header, at its own today, as
// the store holds it now), added up. A sheet with no children shows its own figures.
function Consolidated({ sheetId }: { sheetId: string }) {
  const all = useConsolidatedFigures(sheetId).data;
  const sum = (f: (x: Figures) => bigint) =>
    all === undefined ? undefined : all.reduce((a, x) => a + f(x), 0n);
  const count = sum((x) => BigInt(x.peopleCount));
  const due = sum((x) => x.dueCents);
  const late = sum((x) => x.overdueCents);
  return (
    <section data-testid="consolidated">
      Consolidated (this sheet and its descendants): people{' '}
      <strong data-testid="consolidated-people-count">{count === undefined ? '' : count.toString()}</strong>
      {' · '}Due: <strong data-testid="consolidated-due-total"><Fig v={due === undefined ? '' : fromCents(due)} /></strong>
      {' · '}Overdue: <strong data-testid="consolidated-overdue-total"><Fig v={late === undefined ? '' : fromCents(late)} /></strong>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 0.5, Component: Consolidated });
