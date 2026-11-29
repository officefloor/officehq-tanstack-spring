import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { useClaims, type ClaimStatus } from '../claims/claims';

/** The statuses whose claims each person's row counts. */
const COUNTED: ClaimStatus[] = ['OPEN', 'SETTLED'];

function ClaimCountsHead() {
  return (
    <>
      <th>Open claims</th>
      <th>Settled claims</th>
    </>
  );
}

// How many of a person's own claims are OPEN, and how many SETTLED.
function PersonClaimCounts({ sheet, personId }: { sheet: string; personId: number }) {
  const claims = useClaims(sheet).data ?? [];
  const mine = claims.filter((c) => c.personId === personId);
  return (
    <>
      {COUNTED.map((st) => (
        <td key={st} data-testid={`person-claims-${st}-count`}>
          {mine.filter((c) => c.status === st).length}
        </td>
      ))}
    </>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 18, Component: ClaimCountsHead }),
  PersonCells.fill({ order: 18, Component: PersonClaimCounts }),
];
