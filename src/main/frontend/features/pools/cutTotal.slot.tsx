import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { formatCents, toCents } from '../claims/claimsQuery';
import type { Person } from '../people/peopleQuery';
import { usePeople } from '../people/peopleQuery';
import { trimmedSum } from '../rates/dueTotal';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { usePools } from './poolsQuery';
import type { Pool } from './poolsQuery';

/** A person's cut total in cents: their cuts across every pool they are a member of, added up;
 *  a pool that shows no cut (unbalanced, or no pot) adds nothing. */
export function personCutCents(pools: Pool[], personId: number): number {
  let sum = 0;
  for (const p of pools) {
    for (const m of p.members) {
      if (m.personId === personId && m.cut != null) sum += toCents(m.cut);
    }
  }
  return sum;
}

/** Every person's cut total in cents (untrimmed). */
export function sheetCutFigures(pools: Pool[], people: Person[]): number[] {
  return people.map((p) => personCutCents(pools, p.id));
}

/** The sheet's cut total in cents: every person's cut total added up, trimmed (see {@link trimmedSum}). */
export function sheetCutCents(pools: Pool[], people: Person[]): number {
  return trimmedSum(sheetCutFigures(pools, people));
}

// The "Cut" column of the people table: each person's cut total.
function CutCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const pools = usePools(sheetId, user);
  return <td data-testid="person-cut-total">{pools.data ? formatCents(personCutCents(pools.data, person.id)) : ''}</td>;
}

// The sheet's cut total: everyone's cut total added up, trimmed.
function CutTotal() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const pools = usePools(sheetId, user, sheet.isSuccess);
  const people = usePeople(sheetId, user, sheet.isSuccess);

  if (!user || !sheet.data) return null;

  return (
    <section data-testid="rollup-cut">
      Cut total: <strong data-testid="rollup-cut-total">{pools.data && people.data ? formatCents(sheetCutCents(pools.data, people.data)) : ''}</strong>
      {pools.isError && <p role="alert">The pools could not be loaded.</p>}
    </section>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 16, Component: () => <th>Cut</th> }),
  PersonColumnCells.fill({ order: 16, Component: CutCell }),
  HomeMain.fill({ order: 21.4, Component: CutTotal }),
];
