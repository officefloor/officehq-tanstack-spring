import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import type { Person } from '../people/peopleQuery';
import { statusCount } from '../summary/summary.slot';
import { useClaims } from './claimsQuery';

/** The statuses whose per-person claim count the people table shows. */
const COUNTED = ['OPEN', 'SETTLED'] as const;

// The "Open claims" and "Settled claims" columns of the people table: how many of each person's
// claims are in that status, counted by the same function as the summary and header counts.
function StatusCountCells({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const claims = useClaims(sheetId, user);
  const mine = (claims.data ?? []).filter((c) => c.personId === person.id);
  return (
    <>
      {COUNTED.map((s) => (
        <td key={s} data-testid={`person-claims-${s}-count`}>
          {claims.data ? String(statusCount(mine, s)) : ''}
        </td>
      ))}
    </>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 10.5, Component: () => (<><th>Open claims</th><th>Settled claims</th></>) }),
  PersonColumnCells.fill({ order: 10.5, Component: StatusCountCells }),
];
