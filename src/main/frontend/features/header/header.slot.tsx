import { SheetMain } from '../../slots/defs/sheetMain';
import { useClaims } from '../claims/claims';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { showDue, showHundredths, useCap, useFloor, useRateOn } from '../rates/rates';
import { personDue, usePersonDueOf, useSheetDueTotal } from '../rates/rates.slot';
import { useCrews } from '../crews/crews';
import { crewDueTotal } from '../crews/crews.slot';
import { useSheetToday } from '../sheet/sheetToday';
import { useWatches } from '../watch/watch';
import { STATUSES, statusCount } from '../summary/summary.slot';
import { overdue as personOverdue, useLate } from '../terms/terms';
import { useSheetOverdue } from '../terms/terms.slot';

/** Names are compared trimmed and ignoring case. */
const nameKey = (name: string) => name.trim().toLowerCase();

/** The person on the sheet whose name or an alias is the user's name, or undefined when none is. */
function personFor(people: Person[], user: string): Person | undefined {
  const key = nameKey(user);
  return people.find((p) => nameKey(p.name) === key || (p.aliases ?? []).some((a) => nameKey(a) === key));
}

/** The signed-in user's own figures: the due-total and overdue-total of the person on the sheet
 *  with the user's name (by name or alias); both empty when there is no such person. */
function useMyFigures(sheetId: string, user: string, people: Person[]): { due: string; overdue: string } {
  const claims = useClaims(sheetId).data ?? [];
  const rate = useRateOn(sheetId);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  const cap = useCap(sheetId);
  const me = personFor(people, user);
  if (!me) return { due: '', overdue: '' };
  return {
    due: showDue(personDue(me, claims, rate, today, floor, late, cap, people)),
    overdue: showHundredths(personOverdue(claims, me, today, rate, floor, late).total),
  };
}

/** The signed-in user's crew total: the due-totals of the crews led by the person with the user's
 *  name (by name or alias), added up; empty when there is no such person or they lead no crew. */
function useMyCrewTotal(sheetId: string, user: string, people: Person[]): string {
  const crews = useCrews(sheetId).data ?? [];
  const dueOf = usePersonDueOf(sheetId, user);
  const me = personFor(people, user);
  if (!me) return '';
  const led = crews.filter((c) => c.lead.personId === me.id);
  if (led.length === 0) return '';
  return showHundredths(led.reduce((sum, c) => sum + crewDueTotal(c, people, dueOf), 0n));
}

/** The signed-in user's watched total: the due-totals of the people they watch, added up
 *  (0.00 when they watch no one). */
function useWatchedTotal(sheetId: string, user: string, people: Person[]): string {
  const watched = useWatches(sheetId, user).data ?? [];
  const dueOf = usePersonDueOf(sheetId, user);
  let total = 0n;
  for (const p of people) {
    if (!watched.includes(p.id)) continue;
    const d = dueOf(p);
    if (d !== null) total += d;
  }
  return showHundredths(total);
}

/**
 * The sheet's header counters, shown at all times: the people on the sheet (retired included),
 * the claims in each status (as the summary counts them), and the sheet's due- and overdue-totals
 * (as the rollups show them), and the signed-in user's own due- and overdue-totals, crew total, count of REVIEW claims
 * assigned to them, and the due-totals of the people they watch added up.
 */
function Header({ sheetId, user }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const due = useSheetDueTotal(sheetId, user);
  const overdue = useSheetOverdue(sheetId, user);
  const mine = useMyFigures(sheetId, user, people);
  const myCrew = useMyCrewTotal(sheetId, user, people);
  const watchedTotal = useWatchedTotal(sheetId, user, people);
  const myReviews = claims.filter((c) => c.status === 'REVIEW' && c.reviewAssignee === user).length;
  return (
    <header data-testid="header">
      <span>
        People: <strong data-testid="header-people-count">{people.length}</strong>
      </span>
      {STATUSES.map((s) => (
        <span key={s}>
          {' '}
          {s}: <strong data-testid={`header-claims-${s}-count`}>{statusCount(claims, s)}</strong>
        </span>
      ))}{' '}
      <span>
        Due total: <strong data-testid="header-due-total">{showHundredths(due)}</strong>
      </span>{' '}
      <span>
        Overdue total: <strong data-testid="header-overdue-total">{showHundredths(overdue.total)}</strong>
      </span>{' '}
      <span>
        My due total: <strong data-testid="my-due-total">{mine.due}</strong>
      </span>{' '}
      <span>
        My overdue total: <strong data-testid="my-overdue-total">{mine.overdue}</strong>
      </span>{' '}
      <span>
        My crew due total: <strong data-testid="my-crew-due-total">{myCrew}</strong>
      </span>{' '}
      <span>
        My reviews: <strong data-testid="my-reviews-count">{myReviews}</strong>
      </span>{' '}
      <span>
        Watched due total: <strong data-testid="watched-due-total">{watchedTotal}</strong>
      </span>
    </header>
  );
}

export const contribution = SheetMain.fill({ order: 1, Component: Header });
