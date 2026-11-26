import { useFigure } from '../locale/useLocale';
import { STATUSES, useSheetTotals, useStatusCounts } from '../claims/useSheetTotals';
import { usePeople } from '../people/usePeople';
import { showHundredths } from '../rates/useRates';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useCurrentUser } from '../session/useSession';
import { useClaims } from '../claims/useClaims';
import { overdueOf } from '../claims/useSheetTotals';
import { dueTotalOf } from '../claims/dueTotal';
import { useRates } from '../rates/useRates';
import { useSheetToday } from '../sheet/useSheet';
import { useFloor, useLate } from '../settings/useSettings';
import type { Person } from '../people/usePeople';
import { useCrews } from '../crews/useCrews';
import { crewDueTotalOf } from '../crews/crewDueTotal';
import { useWatches } from '../watches/useWatches';

/** A name as names are compared: trimmed, ignoring case. */
const nameKey = (name: string) => name.trim().toLowerCase();

/** The person on the sheet who has the signed-in user's name (by name or alias), if any. */
function personNamed(people: Person[], user: string | undefined): Person | undefined {
  if (!user || !user.trim()) return undefined;
  const key = nameKey(user);
  return people.find((p) => nameKey(p.name) === key) ?? people.find((p) => (p.aliases ?? []).some((a) => nameKey(a) === key));
}

/**
 * The signed-in user's own figures: the due-total and overdue-total of the person on the sheet who has
 * the user's name (by name or alias); blank when there is no such person. Worked out as the person's row does.
 * Also the user's crew total: the due-totals of the crews that person leads ({@link crewDueTotalOf}, as each
 * crew's row shows it) added up; blank when there is no such person or they lead no crew. And how many
 * REVIEW claims are assigned to the user. And the user's watched total: the due-totals of the people the
 * user watches ({@link dueTotalOf}, as each person's row shows it) added up, an n/a due-total adding
 * nothing; 0.00 when watching no one.
 */
function MyFigures({ sheetId, people }: { sheetId: string; people: Person[] }) {
  const fig = useFigure();
  const [user] = useCurrentUser();
  const claims = useClaims(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const today = useSheetToday(sheetId);
  const floor = useFloor(sheetId);
  const charges = useLate(sheetId, today);
  const crews = useCrews(sheetId).data ?? [];
  const watched = new Set(useWatches(sheetId, user ?? '').data ?? []);
  const watchedDue = showHundredths(
    people.filter((p) => watched.has(p.id))
      .reduce((sum, p) => sum + (dueTotalOf(p, claims, rates, today, floor, charges, people) ?? 0n), 0n),
  );
  const me = personNamed(people, user ?? undefined);
  let due = '';
  let overdueTotal = '';
  let crewDue = '';
  if (me) {
    const led = crews.filter((c) => c.lead.id === me.id);
    if (led.length > 0) {
      crewDue = showHundredths(led.reduce((sum, c) => sum + crewDueTotalOf(c, people, claims, rates, today, floor, charges), 0n));
    }
    const d = dueTotalOf(me, claims, rates, today, floor, charges, people);
    due = d === undefined ? 'n/a' : showHundredths(d);
    overdueTotal = showHundredths(overdueOf(me, claims, rates, today, floor, charges).total);
  }
  // The REVIEW claims a steward assigned to the signed-in user.
  const signedIn = (user ?? '').trim();
  const myReviews = signedIn === '' ? 0 : claims.filter((c) => c.status === 'REVIEW' && (c.reviewAssigned ?? '').trim() === signedIn).length;
  return (
    <>
      {' '}My due total: <strong data-testid="my-due-total">{fig(due)}</strong>{' '}
      My overdue total: <strong data-testid="my-overdue-total">{fig(overdueTotal)}</strong>{' '}
      My crew total: <strong data-testid="my-crew-due-total">{fig(crewDue)}</strong>{' '}
      My reviews: <strong data-testid="my-reviews-count">{myReviews}</strong>{' '}
      Watched total: <strong data-testid="watched-due-total">{fig(watchedDue)}</strong>
    </>
  );
}

/**
 * The sheet's header counters, shown first and at all times: how many people are on the sheet (retired
 * people included), how many claims are in each status (the summary's counts) and the sheet's due-total
 * and overdue-total (the sheet's totals). Each is worked out by the same code as the figure it repeats.
 */
function Header({ sheetId }: { sheetId: string }) {
  const fig = useFigure();
  const people = usePeople(sheetId).data ?? [];
  const byStatus = useStatusCounts(sheetId);
  const { dueTotal, overdueTotal } = useSheetTotals(sheetId);
  return (
    <header data-testid="header">
      People: <strong data-testid="header-people-count">{people.length}</strong>
      {STATUSES.map((s) => (
        <span key={s}>
          {' '}
          {s}: <strong data-testid={`header-claims-${s}-count`}>{byStatus[s]}</strong>
        </span>
      ))}{' '}
      Due total: <strong data-testid="header-due-total">{fig(showHundredths(dueTotal))}</strong>{' '}
      Overdue total: <strong data-testid="header-overdue-total">{fig(showHundredths(overdueTotal))}</strong>
      <MyFigures sheetId={sheetId} people={people} />
    </header>
  );
}

export const contribution = SheetBody.fill({ order: -10, Component: Header });
