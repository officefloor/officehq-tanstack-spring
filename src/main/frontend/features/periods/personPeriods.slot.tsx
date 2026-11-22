import { Fragment } from 'react';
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
        <Fragment key={p.id}>
          <th>Due {p.name}</th>
          <th>Carried {p.name}</th>
        </Fragment>
      ))}
    </>
  );
}

/**
 * A person's due-total for every period on the sheet: their counted claims dated in it, or the
 * figure fixed when the period was closed (0.00 for a person added since); and beside it their
 * carried figure: the dues of claims from periods ending before it still OPEN or PENDING at its end.
 */
function PersonPeriodCells({ sheet, person }: { user: string; sheet: string; person: Person }) {
  const periods = usePeriods(sheet);
  const dues = useDues(sheet);
  return (
    <>
      {(periods.data ?? []).map((p) => (
        <Fragment key={p.id}>
          <td data-testid={`person-period-${p.name}-due-total`}>
            {dues.data ? (dues.data.peoplePeriods?.[person.id]?.[p.name] ?? '0.00') : ''}
          </td>
          <td data-testid={`person-period-${p.name}-carried`}>
            {dues.data ? (dues.data.peopleCarried?.[person.id]?.[p.name] ?? '0.00') : ''}
          </td>
        </Fragment>
      ))}
    </>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 15.2, Component: PersonPeriodColumns }),
  PersonCells.fill({ order: 15.2, Component: PersonPeriodCells }),
];
