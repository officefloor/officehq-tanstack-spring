import { HomePage } from '../../slots/defs/homePage';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { format, hundredths } from '../rates/rates';
import { usePools, type Pool } from './pools';
import { useFigures } from '../locale/locale';
import { usePeople, type Person } from '../people/people';
import { trimmedSum } from '../rates/due.slot';

/** A person's cut total in hundredths: their cuts across every pool they are a member of, added up; a pool that shows
 *  no cut for them (unbalanced, or no pot) adds nothing. */
export function personCutTotal(pools: Pool[], personId: number): bigint {
  let sum = 0n;
  for (const pool of pools) {
    for (const m of pool.members) {
      if (m.pool == null && m.personId === personId && m.cut != null) sum += hundredths(m.cut);
    }
  }
  return sum;
}

/** Every person's cut total in hundredths, untrimmed, in list order (0 for one with no cut). */
export function cutFigures(pools: Pool[], people: Person[]): bigint[] {
  return people.map((p) => personCutTotal(pools, p.id));
}

/** The sheet's cut total in hundredths: everyone's cut total added up, trimmed ({@link trimmedSum}) of the single
 *  highest and lowest person's figure when three or more people have one. */
export function sheetCutTotal(pools: Pool[], people: Person[]): bigint {
  return trimmedSum(cutFigures(pools, people));
}

function CutHead() {
  return <th>Cut total</th>;
}

function PersonCutTotal({ sheet, personId }: { sheet: string; personId: number }) {
  const fig = useFigures();
  const pools = usePools(sheet);
  return <td data-testid="person-cut-total">{fig(format(personCutTotal(pools.data ?? [], personId)))}</td>;
}

function CutTotal({ sheet }: { sheet: string }) {
  const fig = useFigures();
  const pools = usePools(sheet);
  const people = usePeople(sheet).data ?? [];
  return (
    <p>
      Cut total: <strong data-testid="rollup-cut-total">{fig(format(sheetCutTotal(pools.data ?? [], people)))}</strong>
    </p>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 40, Component: CutHead }),
  PersonCells.fill({ order: 40, Component: PersonCutTotal }),
  HomePage.fill({ order: 31.5, Component: CutTotal }),
];
