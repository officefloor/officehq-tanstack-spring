import { AppHeader } from '../../slots/defs/appHeader';
import { formatCents, useClaims } from '../claims/claimsQuery';
import { sheetOverdue, useOverdueInputs } from '../claims/overdue.slot';
import { usePeople } from '../people/peopleQuery';
import { sheetDueCents } from '../rates/due.slot';
import { useRates } from '../rates/ratesQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useFloor, useLate } from '../settings/settingsQuery';
import { useSheet } from '../sheet/sheetQuery';
import { STATUSES, statusCount } from '../summary/summary.slot';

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
      Overdue total: <strong data-testid="header-overdue-total">{overdue}</strong>
    </section>
  );
}

export const contribution = AppHeader.fill({ order: 20, Component: HeaderCounters });
