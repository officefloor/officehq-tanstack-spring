import { SheetMain } from '../../slots/defs/sheetMain';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import type { Person } from '../people/people';
import { usePeople } from '../people/people';
import { hundredths, showHundredths } from '../rates/rates';
import { usePools } from './pools';
import type { Pool } from './pools';

/** A person's cut total: their cuts across every pool they are a member of, added up, as each
 *  pool shows them (a pool that shows no cuts adds nothing). */
export function personCutTotal(personId: number, pools: readonly Pool[]): bigint {
  let total = 0n;
  for (const pool of pools) {
    for (const m of pool.members) {
      if (m.pool === null && m.personId === personId && m.cut !== null) total += hundredths(m.cut);
    }
  }
  return total;
}

function CutHead() {
  return <th>Cut total</th>;
}

function PersonCutTotal({ sheetId, person }: { sheetId: string; user: string; person: Person }) {
  const pools = usePools(sheetId).data ?? [];
  return <td data-testid="person-cut-total">{showHundredths(personCutTotal(person.id, pools))}</td>;
}

/** The sheet's cut total: everyone's cut total added up. */
function CutTotal({ sheetId }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId).data ?? [];
  const pools = usePools(sheetId).data ?? [];
  const total = people.reduce((acc, p) => acc + personCutTotal(p.id, pools), 0n);
  return (
    <section data-testid="cut-rollup">
      <p>
        Cut total: <strong data-testid="rollup-cut-total">{showHundredths(total)}</strong>
      </p>
    </section>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 36, Component: CutHead }),
  PersonRow.fill({ order: 36, Component: PersonCutTotal }),
  SheetMain.fill({ order: 27, Component: CutTotal }),
];
