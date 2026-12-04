import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { useClaims, type ClaimStatus } from '../claims/useClaims';

/** The statuses counted per person, each in its own column. */
const COUNTED: ClaimStatus[] = ['OPEN', 'SETTLED'];

function ClaimCountsHead() {
  return (
    <>
      {COUNTED.map((s) => (
        <th key={s}>{s === 'OPEN' ? 'Open claims' : 'Settled claims'}</th>
      ))}
    </>
  );
}

/** How many of the person's claims are OPEN, and how many SETTLED. */
function PersonClaimCounts({ sheetId, personId }: { sheetId: string; personId: number }) {
  const claims = useClaims(sheetId).data ?? [];
  return (
    <>
      {COUNTED.map((s) => (
        <td key={s}>
          <span data-testid={`person-claims-${s}-count`}>
            {claims.filter((c) => c.personId === personId && c.status === s).length}
          </span>
        </td>
      ))}
    </>
  );
}

export const contributions = [
  PersonHead.fill({ order: 20.5, Component: ClaimCountsHead }),
  PersonRow.fill({ order: 20.5, Component: PersonClaimCounts }),
];
