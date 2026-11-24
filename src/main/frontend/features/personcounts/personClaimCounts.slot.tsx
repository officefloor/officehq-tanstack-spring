import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useClaims } from '../claims/claims';
import type { Claim } from '../claims/claims';
import type { Person } from '../people/people';

/** The statuses whose claim counts each person's row shows. */
const COUNTED = ['OPEN', 'SETTLED'] as const;

/** How many of a person's claims are in a status. */
export function personStatusCount(claims: readonly Claim[], person: Person, status: string): number {
  return claims.filter((c) => c.personId === person.id && c.status === status).length;
}

function ClaimCountsHead() {
  return (
    <>
      <th>Open claims</th>
      <th>Settled claims</th>
    </>
  );
}

/** A person's count of OPEN claims and of SETTLED claims. */
function PersonClaimCounts({ sheetId, person }: { sheetId: string; user: string; person: Person }) {
  const claims = useClaims(sheetId).data ?? [];
  return (
    <>
      {COUNTED.map((s) => (
        <td key={s} data-testid={`person-claims-${s}-count`}>
          {personStatusCount(claims, person, s)}
        </td>
      ))}
    </>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 34, Component: ClaimCountsHead }),
  PersonRow.fill({ order: 34, Component: PersonClaimCounts }),
];
