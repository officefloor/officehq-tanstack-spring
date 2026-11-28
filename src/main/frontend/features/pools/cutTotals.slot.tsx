import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import type { Person } from '../people/people';
import { usePeople } from '../people/people';
import { sumKnown, trimmedSum } from '../rates/rates';
import { usePools } from './pools';
import type { PoolRow } from './pools';
import { useFig } from '../locale/locale';

// Cut totals: a person's cuts across every pool they are a member of, added up (a pool that shows
// no cuts adds nothing), and the sheet's: everyone's added up and trimmed
// (less the single highest and lowest when three or more people have one). The cuts are the server's, as the
// pools list shows them.

/** A person's cut total from the pools as read. */
export function personCutTotal(personId: number, pools: PoolRow[]): string {
  return sumKnown(
    pools.flatMap((p) => p.members.filter((m) => m.personId === personId && m.cut != null).map((m) => m.cut as string)),
  );
}

function CutHead() {
  return <th>Cut total</th>;
}

function CutCell({ person }: { person: Person }) {
  const fig = useFig();
  const pools = usePools();
  return <td data-testid="person-cut-total">{fig(pools.isSuccess ? personCutTotal(person.id, pools.data) : '')}</td>;
}

function CutRollup() {
  const fig = useFig();
  const pools = usePools();
  const people = usePeople();
  const total =
    pools.isSuccess && people.isSuccess ? trimmedSum(people.data.map((p) => personCutTotal(p.id, pools.data))) : '';
  return (
    <section data-testid="rollup-cut">
      Cut total <strong data-testid="rollup-cut-total">{fig(total)}</strong>
    </section>
  );
}

export const contributions = [
  HomeMain.fill({ order: 27.5, Component: CutRollup }),
  PersonColumnHeads.fill({ order: 47, Component: CutHead }),
  PersonColumns.fill({ order: 47, Component: CutCell }),
];
