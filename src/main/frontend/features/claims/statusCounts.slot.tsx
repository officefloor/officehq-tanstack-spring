import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import type { Person } from '../people/people';
import { useClaims } from './claims';

/** The claim statuses counted on each person, in the order shown. */
const STATUSES = ['OPEN', 'SETTLED'] as const;

/** How many of the person's claims are OPEN, and how many SETTLED. */
function StatusCountCells({ sheet, person }: { user: string; sheet: string; person: Person }) {
  const claims = useClaims(sheet);
  return (
    <>
      {STATUSES.map((s) => (
        <td key={s} data-testid={`person-claims-${s}-count`}>
          {claims.data ? String(claims.data.filter((c) => c.personId === person.id && c.status === s).length) : ''}
        </td>
      ))}
    </>
  );
}

export const contributions = [
  PersonColumns.fill({
    order: 15.95,
    Component: () => (
      <>
        <th>Open claims</th>
        <th>Settled claims</th>
      </>
    ),
  }),
  PersonCells.fill({ order: 15.95, Component: StatusCountCells }),
];
