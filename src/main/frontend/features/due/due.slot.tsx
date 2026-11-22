import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import type { Person } from '../people/people';
import { useDues } from './due';

/** A person's due-total: the sum of their counted claims' dues (n/a where the grade has no rate). */
function DueTotalCell({ sheet, person }: { user: string; sheet: string; person: Person }) {
  const dues = useDues(sheet);
  return <td data-testid="person-due-total">{dues.data?.people[person.id] ?? ''}</td>;
}

/** A person's excess: how far the sum of their figures is above the sheet's cap (0.00 otherwise). */
function ExcessCell({ sheet, person }: { user: string; sheet: string; person: Person }) {
  const dues = useDues(sheet);
  return <td data-testid="person-excess">{dues.data ? (dues.data.excess?.[person.id] ?? '0.00') : ''}</td>;
}

/** Whether the person is active (yes/no): an OPEN or PENDING claim that counts, dated within the 30 days up to and including the sheet's today. */
function ActiveCell({ sheet, person }: { user: string; sheet: string; person: Person }) {
  const dues = useDues(sheet);
  return <td data-testid="person-active">{dues.data ? (dues.data.active?.[person.id] ? 'yes' : 'no') : ''}</td>;
}

/** The sheet's due-total: everyone's due-total added up, skipping n/a, less the highest and lowest when three or more. */
function DueTotal({ sheet }: { user: string; sheet: string }) {
  const dues = useDues(sheet);
  return (
    <p>
      Due total: <strong data-testid="rollup-due-total">{dues.data?.total ?? ''}</strong>
    </p>
  );
}

/** A person's overdue count and overdue-total: their counted OPEN and PENDING claims whose due-by has passed. */
function OverdueCells({ sheet, person }: { user: string; sheet: string; person: Person }) {
  const dues = useDues(sheet);
  const o = dues.data ? (dues.data.peopleOverdue[person.id] ?? { count: 0, total: '0.00' }) : undefined;
  return (
    <>
      <td data-testid="person-overdue-count">{o ? String(o.count) : ''}</td>
      <td data-testid="person-overdue-total">{o?.total ?? ''}</td>
    </>
  );
}

/** The sheet's overdue count and overdue-total. */
function OverdueTotal({ sheet }: { user: string; sheet: string }) {
  const dues = useDues(sheet);
  return (
    <p>
      Overdue: <strong data-testid="rollup-overdue-count">{dues.data ? String(dues.data.overdue.count) : ''}</strong>{' '}
      claims, totalling <strong data-testid="rollup-overdue-total">{dues.data?.overdue.total ?? ''}</strong>
    </p>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 15, Component: () => <th>Due</th> }),
  PersonCells.fill({ order: 15, Component: DueTotalCell }),
  PersonColumns.fill({ order: 15.5, Component: () => <th>Excess</th> }),
  PersonCells.fill({ order: 15.5, Component: ExcessCell }),
  PersonColumns.fill({ order: 15.7, Component: () => <th>Active</th> }),
  PersonCells.fill({ order: 15.7, Component: ActiveCell }),
  SheetPanels.fill({ order: 25, Component: DueTotal }),
  PersonColumns.fill({
    order: 16,
    Component: () => (
      <>
        <th>Overdue</th>
        <th>Overdue total</th>
      </>
    ),
  }),
  PersonCells.fill({ order: 16, Component: OverdueCells }),
  SheetPanels.fill({ order: 26, Component: OverdueTotal }),
];
