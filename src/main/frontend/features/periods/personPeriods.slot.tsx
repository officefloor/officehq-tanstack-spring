import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import type { Person } from '../people/people';
import { useDues } from '../due/due';
import { usePeriods } from './periods';

/** One header per period on the sheet, matching PersonPeriodCells. */
function PersonPeriodColumns({ sheet }: { user: string; sheet: string }) {
  const periods = usePeriods(sheet);
  return (
    <>
      {(periods.data ?? []).map((p) => (
        <th key={p.id}>Due {p.name}</th>
      ))}
    </>
  );
}

/**
 * A person's due-total for every period on the sheet: their counted claims dated in it, or the
 * figure fixed when the period was closed (0.00 for a person added since).
 */
function PersonPeriodCells({ sheet, person }: { user: string; sheet: string; person: Person }) {
  const periods = usePeriods(sheet);
  const dues = useDues(sheet);
  return (
    <>
      {(periods.data ?? []).map((p) => (
        <td key={p.id} data-testid={`person-period-${p.name}-due-total`}>
          {dues.data ? (dues.data.peoplePeriods?.[person.id]?.[p.name] ?? '0.00') : ''}
        </td>
      ))}
    </>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 15.2, Component: PersonPeriodColumns }),
  PersonCells.fill({ order: 15.2, Component: PersonPeriodCells }),
];
