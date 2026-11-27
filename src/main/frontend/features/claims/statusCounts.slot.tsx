import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import type { PersonView } from '../people/usePeople';
import { useClaims } from './useClaims';

/** The claim statuses counted per person, each shown as `person-claims-<status>-count`. */
const COUNTED = ['OPEN', 'SETTLED'] as const;

function ClaimCountsHead() {
  return (
    <>
      <th>Open claims</th>
      <th>Settled claims</th>
    </>
  );
}

/** How many of the person's claims are OPEN, and how many SETTLED (by status alone). */
function PersonClaimCounts({ sheetId, person }: { sheetId: string; user: string; person: PersonView }) {
  const mine = (useClaims(sheetId).data ?? []).filter((c) => c.personId === person.id);
  return (
    <>
      {COUNTED.map((s) => (
        <td key={s} data-testid={`person-claims-${s}-count`}>
          {mine.filter((c) => c.status === s).length}
        </td>
      ))}
    </>
  );
}

export const contributions = [
  PersonHead.fill({ order: 23, Component: ClaimCountsHead }),
  PersonCells.fill({ order: 23, Component: PersonClaimCounts }),
];
