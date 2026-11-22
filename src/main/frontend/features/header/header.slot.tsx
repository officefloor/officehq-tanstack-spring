import { SheetPanels } from '../../slots/defs/sheetPanels';
import { useClaims } from '../claims/claims';
import { useDues } from '../due/due';
import { usePeople } from '../people/people';
import { crewDueTotal, useCrews } from '../crews/crews';
import { useWatches } from '../watch/watch';

/** The form of a name compared: without surrounding spaces, ignoring case. */
const keyOf = (name: string) => name.trim().toLowerCase();

/** Two-decimal figures added up, as a two-decimal figure. */
function sumFigures(values: string[]): string {
  const cents = values.reduce((t, v) => t + Math.round(Number(v) * 100), 0);
  const sign = cents < 0 ? '-' : '';
  const a = Math.abs(cents);
  return `${sign}${Math.floor(a / 100)}.${String(a % 100).padStart(2, '0')}`;
}

/** The claim statuses the header counts, in the order shown (the summary's statuses). */
const STATUSES = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'REVIEW'] as const;

/**
 * The sheet's header counters, shown above every panel: how many people are on the sheet (retired
 * people included), how many claims are in each status, and the sheet's due-total and
 * overdue-total, and the signed-in user's own due-total and overdue-total (the person with their name
 * or alias; blank when there is none), and the due-totals of the crews that person leads, added up
 * (blank when they lead none), and how many REVIEW claims are assigned to that user for review, and the
 * due-totals of the people the user watches, added up (0.00 when watching no one). Each reads the same query as the figure it repeats, so they always agree.
 */
function HeaderCounters({ user, sheet }: { user: string; sheet: string }) {
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const dues = useDues(sheet);
  // the signed-in user's own person: one whose name or alias equals theirs, as names are compared
  const userKey = keyOf(user);
  const me = people.data?.find((p) => keyOf(p.name) === userKey || p.aliases.some((a) => keyOf(a) === userKey));
  const myDue = me && dues.data ? (dues.data.people[me.id] ?? '') : '';
  const myOverdue = me && dues.data ? (dues.data.peopleOverdue[me.id]?.total ?? '') : '';
  // the crews that person leads, their due-totals added up (blank when they lead none)
  const crews = useCrews(sheet);
  const led = me ? (crews.data ?? []).filter((c) => c.lead.personId === me.id) : [];
  const myCrewDue = led.length > 0 && dues.data ? sumFigures(led.map((c) => crewDueTotal(c, dues.data.people))) : '';

  // the due-totals of the people the signed-in user watches, added up (0.00 when watching no one)
  const watches = useWatches(sheet, user);
  const watchedDue =
    watches.data && dues.data ? sumFigures(watches.data.map((id) => dues.data.people[id] ?? '0.00')) : '';

  // the REVIEW claims whose review is assigned to the signed-in user
  const myReviews = claims.data
    ? String(claims.data.filter((c) => c.status === 'REVIEW' && c.reviewAssignee != null && keyOf(c.reviewAssignee) === userKey).length)
    : '';

  return (
    <header data-testid="header">
      <span>
        People: <strong data-testid="header-people-count">{people.data ? String(people.data.length) : ''}</strong>
      </span>
      {STATUSES.map((s) => (
        <span key={s}>
          {' '}
          {s}:{' '}
          <strong data-testid={`header-claims-${s}-count`}>
            {claims.data ? String(claims.data.filter((c) => c.status === s).length) : ''}
          </strong>
        </span>
      ))}
      <span>
        {' '}
        Due total: <strong data-testid="header-due-total">{dues.data?.total ?? ''}</strong>
      </span>
      <span>
        {' '}
        Overdue total: <strong data-testid="header-overdue-total">{dues.data?.overdue.total ?? ''}</strong>
      </span>
      <span>
        {' '}
        My due total: <strong data-testid="my-due-total">{myDue}</strong>
      </span>
      <span>
        {' '}
        My overdue total: <strong data-testid="my-overdue-total">{myOverdue}</strong>
      </span>
      <span>
        {' '}
        My crew due total: <strong data-testid="my-crew-due-total">{myCrewDue}</strong>
      </span>
      <span>
        {' '}
        My reviews: <strong data-testid="my-reviews-count">{myReviews}</strong>
      </span>
      <span>
        {' '}
        Watched due total: <strong data-testid="watched-due-total">{watchedDue}</strong>
      </span>
    </header>
  );
}

export const contribution = SheetPanels.fill({ order: -10, Component: HeaderCounters });
