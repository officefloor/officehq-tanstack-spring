import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { usePeople, type PersonView } from '../people/usePeople';
import { usePools, type PoolView } from './usePools';

// Cuts are two-decimal strings; add them up in whole cents so no rounding creeps in.
const cents = (s: string) => Math.round(Number(s) * 100);
const money = (c: number) => {
  const sign = c < 0 ? '-' : '';
  const a = Math.abs(c);
  return `${sign}${Math.floor(a / 100)}.${String(a % 100).padStart(2, '0')}`;
};

/** A person's cut total, in cents: their cuts across every pool they are a member of (a pool showing no cuts adds nothing). */
function personCutCents(pools: PoolView[], personId: number): number {
  let total = 0;
  for (const p of pools) {
    for (const m of p.members) {
      if (m.personId === personId && m.cut !== null) total += cents(m.cut);
    }
  }
  return total;
}

/**
 * The sheet's cut total, in cents: every person's cut total added up, leaving out the single highest
 * and the single lowest when three or more people have one.
 */
function sheetCutCents(pools: PoolView[], people: PersonView[]): number {
  const figures = people.map((p) => personCutCents(pools, p.id)).sort((a, b) => a - b);
  const kept = figures.length >= 3 ? figures.slice(1, -1) : figures;
  return kept.reduce((s, v) => s + v, 0);
}

function CutTotalHead() {
  return <th>Cut total</th>;
}

function PersonCutTotal({ sheetId, person }: { sheetId: string; user: string; person: PersonView }) {
  const pools = usePools(sheetId);
  return <td data-testid="person-cut-total">{money(personCutCents(pools.data ?? [], person.id))}</td>;
}

function SheetCutTotal({ sheetId }: { sheetId: string; user: string }) {
  const pools = usePools(sheetId);
  const people = usePeople(sheetId);
  return (
    <section data-testid="cut-rollup">
      <p>
        Cut total: <strong data-testid="rollup-cut-total">{money(sheetCutCents(pools.data ?? [], people.data ?? []))}</strong>
      </p>
    </section>
  );
}

export const contributions = [
  PersonHead.fill({ order: 54, Component: CutTotalHead }),
  PersonCells.fill({ order: 54, Component: PersonCutTotal }),
  SheetBody.fill({ order: 7.9, Component: SheetCutTotal }),
];
