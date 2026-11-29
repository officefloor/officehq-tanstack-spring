import { HomePage } from '../../slots/defs/homePage';
import { useClaims } from '../claims/claims';
import { sheetOverdue } from '../overdue/overdue';
import { usePeople } from '../people/people';
import { format, useRates } from '../rates/rates';
import { sheetDue } from '../rates/due.slot';
import { useCap, useFloor, useLate, useSettings, useTerms } from '../settings/settings';
import { useSheetToday } from '../sheet/today';
import { STATUSES } from '../summary/summary.slot';

/** A sheet's own figures as its header shows them: how many people are on it (retired ones included), its due-total and
 *  its overdue-total (in hundredths); `loaded` once everything they are worked from has been read. */
export function useSheetFigures(sheet: string) {
  const peopleQ = usePeople(sheet);
  const claimsQ = useClaims(sheet);
  const ratesQ = useRates(sheet);
  const settingsQ = useSettings(sheet);
  const people = peopleQ.data ?? [];
  const claims = claimsQ.data ?? [];
  const rates = ratesQ.data;
  const today = useSheetToday(sheet);
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const cap = useCap(sheet);
  const terms = useTerms(sheet);
  const due = sheetDue(people, claims, rates, today, floor, late, cap);
  const overdue = sheetOverdue(people, claims, rates, floor, terms, today, late.pct, late.policyDate, late.grace);
  const loaded = !!peopleQ.data && !!claimsQ.data && !!rates && !!settingsQ.data && today !== undefined;
  return { people, claims, due, overdue, loaded };
}

// The sheet's header, shown at the top at all times: how many people are on the sheet (retired ones included), how
// many claims are in each status, and the sheet's due-total and overdue-total — each worked by the same function as
// the figure it repeats (the summary's status counts, the rollup totals).
function Header({ sheet }: { sheet: string }) {
  const { people, claims, due, overdue } = useSheetFigures(sheet);
  return (
    <header data-testid="header">
      People: <strong data-testid="header-people-count">{people.length}</strong>
      {STATUSES.map((s) => (
        <span key={s}>
          {' · '}
          {s}: <strong data-testid={`header-claims-${s}-count`}>{claims.filter((c) => c.status === s).length}</strong>
        </span>
      ))}
      {' · '}Due total: <strong data-testid="header-due-total">{format(due)}</strong>
      {' · '}Overdue total: <strong data-testid="header-overdue-total">{format(overdue.total)}</strong>
    </header>
  );
}

export const contribution = HomePage.fill({ order: -100, Component: Header });
