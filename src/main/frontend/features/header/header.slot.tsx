import { SheetBody } from '../../slots/defs/sheetBody';
import { type ClaimStatus, type Late, dueTotal, live, overdueFigures, overdueTotals, personDueOf, useClaims } from '../claims/claims';
import { personNamed, usePeople } from '../people/people';
import { useSettings } from '../access/access';
import { useCurrentUser, useSheetToday } from '../session/session';
import { NA, fromHundredths, hundredths, rateOf, useRates } from '../rates/rates';
import { useCrews } from '../crews/crews';
import { Fig } from '../locale/Fig';
import { useCutTotals } from '../pools/pools';

/** Every status a claim can be in, as the summary counts them. */
const STATUSES: ClaimStatus[] = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'REVIEW'];

/** The sheet's header counters, always shown at the top of the sheet: how many people are on it
 *  (retired people included), how many claims are in each status (as the summary counts them), and
 *  the sheet's due-total and overdue-total (as the sheet's totals work them out). Alongside, the
 *  signed-in user's own figures: the due-total and overdue-total of the person on the sheet with
 *  the user's name (by name or alias), as their row shows them; blank when there is no such person.
 *  And the user's crew total: the due-totals of the crews that person leads, added up; blank when
 *  they lead none. And how many REVIEW claims are assigned to the signed-in user for review. And the
 *  user's watched total: the due-totals of the people the user watches, added up (0.00 watching no one). */
function Header({ sheet }: { sheet: string }) {
  const claims = useClaims(sheet);
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const settings = useSettings(sheet);
  const cuts = useCutTotals(sheet);
  const today = useSheetToday();
  const loaded = claims.data && people.data && rates.data && today && settings.data;
  const lateOn: Late | undefined = settings.data
    ? { terms: settings.data.terms, today, pct: settings.data.latePct, policy: settings.data.policyDate, cap: settings.data.cap, caps: settings.data.caps, cuts } : undefined;
  const due = loaded ? dueTotal(claims.data!, people.data!, rates.data, today, settings.data!.floor, lateOn!) : '';
  const [user] = useCurrentUser();
  const me = loaded ? personNamed(people.data!, user) : undefined;
  const myDue = me ? personDueOf(me, claims.data!, people.data!, rates.data, settings.data!.floor, lateOn!) : undefined;
  const myLate = me ? overdueFigures(live(claims.data!, people.data!, today).filter((c) => c.personId === me.id), lateOn!,
    rateOf(rates.data, me.grade, today), rates.data, me.grades, settings.data!.floor) : undefined;
  const crews = useCrews(sheet);
  const led = me && crews.data ? crews.data.filter((c) => c.leadId === me.id) : [];
  const myCrewDue = led.length > 0 ? fromHundredths(led.reduce((sum, c) => (c.dueTotal === NA ? sum : sum + hundredths(c.dueTotal)), 0n)) : '';
  const watchedDue = loaded
    ? fromHundredths(people.data!.filter((p) => (p.watchers ?? []).includes((user ?? '').trim())).reduce((sum, p) => {
      const d = personDueOf(p, claims.data!, people.data!, rates.data, settings.data!.floor, lateOn!);
      return d === undefined ? sum : sum + d;
    }, 0n))
    : '';
  const myReviews = claims.data
    ? claims.data.filter((c) => c.status === 'REVIEW' && c.reviewAssigned != null && c.reviewAssigned === (user ?? '').trim()).length
    : '';
  const late = loaded ? overdueTotals(claims.data!, people.data!, rates.data, today, settings.data!.floor, lateOn!) : undefined;
  return (
    <header data-testid="header">
      People <strong data-testid="header-people-count"><Fig>{people.data ? people.data.length : ''}</Fig></strong>
      {STATUSES.map((s) => (
        <span key={s}>
          {' '}{s}{' '}
          <strong data-testid={`header-claims-${s}-count`}><Fig>
            {claims.data ? claims.data.filter((c) => c.status === s).length : ''}
          </Fig></strong>
        </span>
      ))}{' '}
      Due total <strong data-testid="header-due-total"><Fig>{due}</Fig></strong>{' '}
      Overdue total <strong data-testid="header-overdue-total"><Fig>{late ? fromHundredths(late.total) : ''}</Fig></strong>{' '}
      My due <strong data-testid="my-due-total"><Fig>{me ? (myDue === undefined ? NA : fromHundredths(myDue)) : ''}</Fig></strong>{' '}
      My overdue <strong data-testid="my-overdue-total"><Fig>{myLate ? fromHundredths(myLate.total) : ''}</Fig></strong>{' '}
      My crew due <strong data-testid="my-crew-due-total"><Fig>{myCrewDue}</Fig></strong>{' '}
      My reviews <strong data-testid="my-reviews-count"><Fig>{myReviews}</Fig></strong>{' '}
      Watched due <strong data-testid="watched-due-total"><Fig>{watchedDue}</Fig></strong>
    </header>
  );
}

export const contribution = SheetBody.fill({ order: 0, Component: Header });
