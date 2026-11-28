import { AppHeader } from '../../slots/defs/appHeader';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { useClaims } from '../claims/claims';
import { STATUSES } from '../summary/summary.slot';
import { usePeopleDueTotal, usePersonDueTotal, useSheetDueTotal } from '../rates/rates.slot';
import { usePersonOverdueTotal, useSheetOverdue } from '../overdue/overdue.slot';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { useFig } from '../locale/locale';
import { useCrews } from '../crews/crews';
import { sumKnown } from '../rates/rates';
import { useWatches } from '../watch/watch.slot';

// The header's counters, shown at all times: the sheet's people (retired included), its claims per
// status (as the summary counts them), and its due-total and overdue-total (as the rollups show them).
// Each repeats a figure computed by the same code that computes the original, so they always agree.
// The signed-in user's own figures: those of the person on the sheet who has the user's name, by
// name or alias, as names are compared (without regard to case); nothing when there is none.
// The user's crew total: the due-totals of the crews that person leads (as the crews show them),
// added up; nothing when there is no such person or they lead no crew.
// The user's watched total: the due-totals of the people the user watches (as their rows show
// them), added up; 0.00 when watching no one.
const nameKey = (name: string) => name.trim().toLowerCase();

function findByName(people: Person[], user: string): Person | undefined {
  const key = nameKey(user);
  return people.find((p) => nameKey(p.name) === key || p.aliases.some((a) => nameKey(a) === key));
}

function HeaderCounters() {
  const fig = useFig();
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const people = usePeople();
  const claims = useClaims();
  const due = useSheetDueTotal();
  const overdue = useSheetOverdue();
  const me = people.isSuccess && user ? findByName(people.data, user) : undefined;
  const myDue = usePersonDueTotal(me);
  const myOverdue = usePersonOverdueTotal(me);
  const crews = useCrews();
  const led = me && crews.isSuccess ? crews.data.filter((c) => c.leadId === me.id) : [];
  const myCrewDue = led.length > 0 ? sumKnown(led.map((c) => c.dueTotal)) : '';
  const watches = useWatches();
  const watched = people.isSuccess && watches.isSuccess ? people.data.filter((p) => watches.data.includes(p.id)) : undefined;
  const watchedDue = usePeopleDueTotal(watched);
  // the REVIEW claims whose review is assigned to the signed-in user (names compared without regard to case)
  const myReviews = claims.isSuccess
    ? claims.data.filter((c) => c.status === 'REVIEW' && c.reviewAssigned != null && nameKey(c.reviewAssigned) === nameKey(user)).length
    : '';
  if (!user || !sheet) return null;
  return (
    <div data-testid="header-counters">
      <span>
        People <strong data-testid="header-people-count">{people.isSuccess ? people.data.length : ''}</strong>
      </span>
      {STATUSES.map((s) => (
        <span key={s}>
          {' '}
          {s}{' '}
          <strong data-testid={`header-claims-${s}-count`}>
            {claims.isSuccess ? claims.data.filter((c) => c.status === s).length : ''}
          </strong>
        </span>
      ))}
      <span>
        {' '}
        Due <strong data-testid="header-due-total">{fig(due)}</strong>
      </span>
      <span>
        {' '}
        Overdue <strong data-testid="header-overdue-total">{fig(overdue.total)}</strong>
      </span>
      <span>
        {' '}
        My due <strong data-testid="my-due-total">{fig(myDue)}</strong>
      </span>
      <span>
        {' '}
        My overdue <strong data-testid="my-overdue-total">{fig(myOverdue)}</strong>
      </span>
      <span>
        {' '}
        My crews due <strong data-testid="my-crew-due-total">{fig(myCrewDue)}</strong>
      </span>
      <span>
        {' '}
        Watched due <strong data-testid="watched-due-total">{fig(watchedDue)}</strong>
      </span>
      <span>
        {' '}
        My reviews <strong data-testid="my-reviews-count">{myReviews}</strong>
      </span>
    </div>
  );
}

export const contribution = AppHeader.fill({ order: 30, Component: HeaderCounters });
