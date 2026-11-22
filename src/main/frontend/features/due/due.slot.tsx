import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import type { Person } from '../people/people';
import { useDues } from './due';

/** A person's due-total: the sum of their counted claims' dues (n/a where the grade has no rate). */
function DueTotalCell({ sheet, person }: { user: string; sheet: string; person: Person }) {
  const dues = useDues(sheet);
  return <td data-testid="person-due-total">{dues.data?.people[person.id] ?? ''}</td>;
}

/** The sheet's due-total: everyone's due-total added up, skipping n/a. */
function DueTotal({ sheet }: { user: string; sheet: string }) {
  const dues = useDues(sheet);
  return (
    <p>
      Due total: <strong data-testid="rollup-due-total">{dues.data?.total ?? ''}</strong>
    </p>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 15, Component: () => <th>Due</th> }),
  PersonCells.fill({ order: 15, Component: DueTotalCell }),
  SheetPanels.fill({ order: 25, Component: DueTotal }),
];
