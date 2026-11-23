import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import type { Person } from '../people/people';
import { useDues } from './due';
import { useColumnShown } from '../columns/columns';
import { useSettings } from '../access/access';

/** A person's due-total: the sum of their counted claims' dues (n/a where the grade has no rate). */
function DueTotalCell({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const dues = useDues(sheet);
  if (!useColumnShown(user, sheet, 'due-total')) return null;
  return <td data-testid="person-due-total">{dues.data?.people[person.id] ?? ''}</td>;
}

/** A person's excess: how far the sum of their figures is above the sheet's cap (0.00 otherwise). */
function ExcessCell({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const dues = useDues(sheet);
  if (!useColumnShown(user, sheet, 'excess')) return null;
  return <td data-testid="person-excess">{dues.data ? (dues.data.excess?.[person.id] ?? '0.00') : ''}</td>;
}

/** Whether the person is active (yes/no): an OPEN or PENDING claim that counts, dated within the 30 days up to and including the sheet's today. */
function ActiveCell({ sheet, person }: { user: string; sheet: string; person: Person }) {
  const dues = useDues(sheet);
  return <td data-testid="person-active">{dues.data ? (dues.data.active?.[person.id] ? 'yes' : 'no') : ''}</td>;
}

/** A person's counted OPEN and PENDING claims' dues split by the claim's age on the sheet's today. */
function AgedCells({ sheet, person }: { user: string; sheet: string; person: Person }) {
  const dues = useDues(sheet);
  const a = dues.data ? (dues.data.aged?.[person.id] ?? { upTo30: '0.00', upTo60: '0.00', over60: '0.00' }) : undefined;
  return (
    <>
      <td data-testid="person-aged-0-30">{a?.upTo30 ?? ''}</td>
      <td data-testid="person-aged-31-60">{a?.upTo60 ?? ''}</td>
      <td data-testid="person-aged-61">{a?.over60 ?? ''}</td>
    </>
  );
}

/** A person's settled-total and open-total: the dues of their counted SETTLED, and OPEN and PENDING, claims. */
function SettledOpenCells({ sheet, person }: { user: string; sheet: string; person: Person }) {
  const dues = useDues(sheet);
  return (
    <>
      <td data-testid="person-settled-total">{dues.data ? (dues.data.settled?.[person.id] ?? '0.00') : ''}</td>
      <td data-testid="person-open-total">{dues.data ? (dues.data.open?.[person.id] ?? '0.00') : ''}</td>
    </>
  );
}

/** The sheet's settled-total and open-total: everyone's added up, trimmed (highest and lowest left out with three or more). */
function SettledOpenTotal({ sheet }: { user: string; sheet: string }) {
  const dues = useDues(sheet);
  return (
    <p>
      Settled total: <strong data-testid="rollup-settled-total">{dues.data?.settledTotal ?? ''}</strong>{' '}
      Open total: <strong data-testid="rollup-open-total">{dues.data?.openTotal ?? ''}</strong>
    </p>
  );
}

/** The sheet's OPEN and PENDING dues by age: the people's aged buckets added up, not trimmed. */
function AgedTotal({ sheet }: { user: string; sheet: string }) {
  const dues = useDues(sheet);
  const a = dues.data?.agedTotal;
  return (
    <p>
      Due by age: 0–30 days <strong data-testid="rollup-aged-0-30">{a?.upTo30 ?? ''}</strong>{' '}
      31–60 days <strong data-testid="rollup-aged-31-60">{a?.upTo60 ?? ''}</strong>{' '}
      61+ days <strong data-testid="rollup-aged-61">{a?.over60 ?? ''}</strong>
    </p>
  );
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
function OverdueCells({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const dues = useDues(sheet);
  const showCount = useColumnShown(user, sheet, 'overdue-count');
  const showTotal = useColumnShown(user, sheet, 'overdue-total');
  const o = dues.data ? (dues.data.peopleOverdue[person.id] ?? { count: 0, total: '0.00' }) : undefined;
  return (
    <>
      {showCount && <td data-testid="person-overdue-count">{o ? String(o.count) : ''}</td>}
      {showTotal && <td data-testid="person-overdue-total">{o?.total ?? ''}</td>}
    </>
  );
}

/** A person's score: settled-total / 100 minus 5 per counted overdue claim, rounded half to even to a whole number. */
function ScoreCell({ sheet, person }: { user: string; sheet: string; person: Person }) {
  const dues = useDues(sheet);
  return <td data-testid="person-score">{dues.data ? (dues.data.score?.[person.id] ?? '0') : ''}</td>;
}

/** A person's band while both score thresholds are set: HIGH at or above the high one, MID at or above the mid one, else LOW; blank otherwise. */
function BandCell({ sheet, person }: { user: string; sheet: string; person: Person }) {
  const dues = useDues(sheet);
  const settings = useSettings(sheet);
  let band = '';
  const mid = settings.data?.scoreMid ?? '';
  const high = settings.data?.scoreHigh ?? '';
  if (dues.data && mid !== '' && high !== '') {
    const score = Number(dues.data.score?.[person.id] ?? '0');
    band = score >= Number(high) ? 'HIGH' : score >= Number(mid) ? 'MID' : 'LOW';
  }
  return <td data-testid="person-band">{band}</td>;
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

/** For every tag ever used on the sheet, the due of the counted claims carrying it. */
function TagTotals({ sheet }: { user: string; sheet: string }) {
  const dues = useDues(sheet);
  const tags = Object.entries(dues.data?.tags ?? {}).sort(([a], [b]) => (a < b ? -1 : a > b ? 1 : 0));
  if (tags.length === 0) return null;
  return (
    <p data-testid="tag-totals">
      Due by tag:{' '}
      {tags.map(([tag, total]) => (
        <span key={tag}>
          {tag}: <strong data-testid={`tag-${tag}-due-total`}>{total}</strong>{' '}
        </span>
      ))}
    </p>
  );
}

/** For every calendar month (yyyy-mm) any claim is dated in, the due of the counted claims dated in it. */
function MonthTotals({ sheet }: { user: string; sheet: string }) {
  const dues = useDues(sheet);
  const months = Object.entries(dues.data?.months ?? {}).sort(([a], [b]) => (a < b ? -1 : a > b ? 1 : 0));
  if (months.length === 0) return null;
  return (
    <p data-testid="month-totals">
      Due by month:{' '}
      {months.map(([month, total]) => (
        <span key={month}>
          {month}: <strong data-testid={`month-${month}-due-total`}>{total}</strong>{' '}
        </span>
      ))}
    </p>
  );
}

export const contributions = [
  SheetPanels.fill({ order: 26.6, Component: MonthTotals }),
  SheetPanels.fill({ order: 26.5, Component: TagTotals }),
  PersonColumns.fill({ order: 15, Component: () => <th>Due</th> }),
  PersonCells.fill({ order: 15, Component: DueTotalCell }),
  PersonColumns.fill({ order: 15.5, Component: () => <th>Excess</th> }),
  PersonCells.fill({ order: 15.5, Component: ExcessCell }),
  PersonColumns.fill({ order: 15.7, Component: () => <th>Active</th> }),
  PersonCells.fill({ order: 15.7, Component: ActiveCell }),
  PersonColumns.fill({
    order: 15.8,
    Component: () => (
      <>
        <th>0–30 days</th>
        <th>31–60 days</th>
        <th>61+ days</th>
      </>
    ),
  }),
  PersonCells.fill({ order: 15.8, Component: AgedCells }),
  SheetPanels.fill({ order: 25, Component: DueTotal }),
  PersonColumns.fill({
    order: 15.9,
    Component: () => (
      <>
        <th>Settled total</th>
        <th>Open total</th>
      </>
    ),
  }),
  PersonCells.fill({ order: 15.9, Component: SettledOpenCells }),
  SheetPanels.fill({ order: 25.5, Component: SettledOpenTotal }),
  SheetPanels.fill({ order: 25.6, Component: AgedTotal }),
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
  PersonColumns.fill({ order: 16.1, Component: () => <th>Score</th> }),
  PersonCells.fill({ order: 16.1, Component: ScoreCell }),
  PersonColumns.fill({ order: 16.2, Component: () => <th>Band</th> }),
  PersonCells.fill({ order: 16.2, Component: BandCell }),
];
