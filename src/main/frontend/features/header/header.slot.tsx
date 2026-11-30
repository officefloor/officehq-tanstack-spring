import { SheetBody } from '../../slots/defs/sheetBody';
import { type ClaimStatus, type Late, dueTotal, overdueTotals, useClaims } from '../claims/claims';
import { usePeople } from '../people/people';
import { useSettings } from '../access/access';
import { useSheetToday } from '../session/session';
import { fromHundredths, useRates } from '../rates/rates';

/** Every status a claim can be in, as the summary counts them. */
const STATUSES: ClaimStatus[] = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID'];

/** The sheet's header counters, always shown at the top of the sheet: how many people are on it
 *  (retired people included), how many claims are in each status (as the summary counts them), and
 *  the sheet's due-total and overdue-total (as the sheet's totals work them out). */
function Header({ sheet }: { sheet: string }) {
  const claims = useClaims(sheet);
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const settings = useSettings(sheet);
  const today = useSheetToday();
  const loaded = claims.data && people.data && rates.data && today && settings.data;
  const lateOn: Late | undefined = settings.data
    ? { terms: settings.data.terms, today, pct: settings.data.latePct, policy: settings.data.policyDate, cap: settings.data.cap } : undefined;
  const due = loaded ? dueTotal(claims.data!, people.data!, rates.data, today, settings.data!.floor, lateOn!) : '';
  const late = loaded ? overdueTotals(claims.data!, people.data!, rates.data, today, settings.data!.floor, lateOn!) : undefined;
  return (
    <header data-testid="header">
      People <strong data-testid="header-people-count">{people.data ? people.data.length : ''}</strong>
      {STATUSES.map((s) => (
        <span key={s}>
          {' '}{s}{' '}
          <strong data-testid={`header-claims-${s}-count`}>
            {claims.data ? claims.data.filter((c) => c.status === s).length : ''}
          </strong>
        </span>
      ))}{' '}
      Due total <strong data-testid="header-due-total">{due}</strong>{' '}
      Overdue total <strong data-testid="header-overdue-total">{late ? fromHundredths(late.total) : ''}</strong>
    </header>
  );
}

export const contribution = SheetBody.fill({ order: 0, Component: Header });
