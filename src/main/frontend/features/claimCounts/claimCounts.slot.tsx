import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import type { Person } from '../people/people';
import { useClaims } from '../claims/claims';
import type { Claim, ClaimStatus } from '../claims/claims';

// Claim counts: each person's row shows how many of their own claims are OPEN and how many are
// SETTLED, by the claims' status as the store holds it.

const STATUSES = ['OPEN', 'SETTLED'] as const satisfies ReadonlyArray<ClaimStatus>;

/** How many of a person's own claims have the status. */
export function personStatusCount(personId: number, claims: ReadonlyArray<Claim>, status: ClaimStatus): number {
  return claims.filter((c) => c.personId === personId && c.status === status).length;
}

function CountHeads() {
  return (
    <>
      <th>Open claims</th>
      <th>Settled claims</th>
    </>
  );
}

function CountCells({ person }: { person: Person }) {
  const claims = useClaims();
  return (
    <>
      {STATUSES.map((s) => (
        <td key={s} data-testid={`person-claims-${s}-count`}>
          {claims.isSuccess ? personStatusCount(person.id, claims.data, s) : ''}
        </td>
      ))}
    </>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 21.6, Component: CountHeads }),
  PersonColumns.fill({ order: 21.6, Component: CountCells }),
];
