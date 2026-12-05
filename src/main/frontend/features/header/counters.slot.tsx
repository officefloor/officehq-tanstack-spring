import { AppHeader } from '../../slots/defs/appHeader';
import { formatCents, myReviewCount, toCents, useClaims } from '../claims/claimsQuery';
import { crewDueTotal } from '../crews/crews.slot';
import { useCrews } from '../crews/crewsQuery';
import { overdueOf, sheetOverdue, useOverdueInputs } from '../claims/overdue.slot';
import { usePeople } from '../people/peopleQuery';
import { sheetDueCents } from '../rates/due.slot';
import { dueTotal } from '../rates/dueTotal';
import type { Person } from '../people/peopleQuery';
import { NA, useRates } from '../rates/ratesQuery';
import { useWatches } from '../watch/watchQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useFloor, useLate } from '../settings/settingsQuery';
import { useSheet } from '../sheet/sheetQuery';
import { STATUSES, statusCount } from '../summary/summary.slot';

/** A name as names are compared: trimmed and lower-cased. */
const nameKey = (name: string) => name.trim().toLowerCase();

/** The person on the sheet who has the user's name, by name or alias; undefined when there is none. */
function personOf(people: Person[], user: string): Person | undefined {
  const key = nameKey(user);
  return people.find((p) => nameKey(p.name) === key || p.aliases.some((a) => nameKey(a) === key));
}

// The header's counters, shown at all times: the people on the sheet (retired included), the claims
// per status, and the sheet's due-total and overdue-total. Each is worked out by the same function
// as the figure it repeats (the summary's status counts, the sheet's totals), so they always agree.
function HeaderCounters() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const claims = useClaims(sheetId, user, sheet.isSuccess);
  const rates = useRates(sheetId, user, sheet.isSuccess);
  const floor = useFloor(sheetId, user, sheet.isSuccess);
  const late = useLate(sheetId, user, sheet.isSuccess);
  const overdueInputs = useOverdueInputs(sheetId, user, sheet.isSuccess);
  const crews = useCrews(sheetId, user, sheet.isSuccess);
  const watches = useWatches(sheetId, sheet.isSuccess ? user : '');

  if (!user || !sheet.data) return null;
  const today = sheet.data.today ?? '';

  const due =
    people.data && claims.data && rates.data && today && floor && late
      ? formatCents(sheetDueCents(people.data, claims.data, rates.data, today, floor, late))
      : '';
  const overdue =
    people.data && overdueInputs
      ? formatCents(
          sheetOverdue(people.data, overdueInputs.claims, overdueInputs.rates, overdueInputs.floor, overdueInputs.late).cents,
        )
      : '';

  // the signed-in user's own figures: those of the person on the sheet with the user's name
  const me = people.data ? personOf(people.data, user) : undefined;
  const myDue =
    me && claims.data && rates.data && today && floor && late ? dueTotal(me, claims.data, rates.data, today, floor, late, people.data) : '';
  const myOverdue =
    me && overdueInputs
      ? formatCents(overdueOf(me, overdueInputs.claims, overdueInputs.rates, overdueInputs.floor, overdueInputs.late).cents)
      : '';
  // the user's crew total: the due-totals of the crews their person leads, added up; blank when they lead none
  const led = me && crews.data ? crews.data.filter((c) => c.leadId === me.id) : [];
  const myCrewDue =
    led.length > 0 && people.data && claims.data && rates.data && today && floor && late
      ? formatCents(
          led.reduce((sum, c) => sum + toCents(crewDueTotal(c, people.data!, claims.data!, rates.data!, today, floor, late)), 0),
        )
      : '';

  // the due-totals of the people the user watches, added up (n/a skipped); 0.00 when watching no one
  const watchedDue =
    watches.data && people.data && claims.data && rates.data && today && floor && late
      ? formatCents(
          people.data
            .filter((p) => watches.data!.includes(p.id))
            .map((p) => dueTotal(p, claims.data!, rates.data!, today, floor, late, people.data))
            .filter((d) => d !== NA)
            .reduce((sum, d) => sum + toCents(d), 0),
        )
      : '';

  return (
    <section data-testid="header-counters">
      People: <strong data-testid="header-people-count">{people.data ? String(people.data.length) : ''}</strong>
      {STATUSES.map((s) => (
        <span key={s}>
          {' '}
          {s}: <strong data-testid={`header-claims-${s}-count`}>{claims.data ? String(statusCount(claims.data, s)) : ''}</strong>
        </span>
      ))}{' '}
      Due total: <strong data-testid="header-due-total">{due}</strong>{' '}
      Overdue total: <strong data-testid="header-overdue-total">{overdue}</strong>{' '}
      My due total: <strong data-testid="my-due-total">{myDue}</strong>{' '}
      My overdue total: <strong data-testid="my-overdue-total">{myOverdue}</strong>{' '}
      My crew due total: <strong data-testid="my-crew-due-total">{myCrewDue}</strong>{' '}
      My reviews: <strong data-testid="my-reviews-count">{claims.data ? String(myReviewCount(claims.data, user)) : ''}</strong>{' '}
      Watched due total: <strong data-testid="watched-due-total">{watchedDue}</strong>
    </section>
  );
}

export const contribution = AppHeader.fill({ order: 20, Component: HeaderCounters });
