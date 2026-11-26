import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { useClaims } from '../claims/useClaims';
import type { ClaimStatus } from '../claims/useClaims';
import type { Person } from './usePeople';

/** The statuses a person's claims are counted by, each in its own cell. */
const COUNTED: ClaimStatus[] = ['OPEN', 'SETTLED'];

/**
 * How many of the person's own claims are OPEN and how many SETTLED, as the store holds them now
 * (a hold, a deferral or a retirement changes no status, so none changes these counts).
 */
function PersonClaimCounts({ sheetId, person }: { sheetId: string; user: string; person: Person }) {
  const claims = useClaims(sheetId).data ?? [];
  const mine = claims.filter((c) => c.personId === person.id);
  return (
    <td>
      {COUNTED.map((status, i) => (
        <span key={status}>
          {i > 0 && ' / '}
          {status.toLowerCase()}{' '}
          <span data-testid={`person-claims-${status}-count`}>{mine.filter((c) => c.status === status).length}</span>
        </span>
      ))}
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 5, Component: () => <th>Claims</th> }),
  PersonCells.fill({ order: 5, Component: PersonClaimCounts }),
];
