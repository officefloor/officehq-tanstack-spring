import { SheetMain } from '../../slots/defs/sheetMain';
import { useClaims } from '../claims/claims';
import { useDelegations } from '../delegation/delegation';
import { useSheetToday } from '../sheet/sheetToday';
import { useSettings } from '../roles/roles';
import { statusCount } from '../summary/summary.slot';
import { useSheetOverdue } from '../terms/terms.slot';

/** Names are compared trimmed and ignoring case. */
const nameKey = (name: string) => name.trim().toLowerCase();

/**
 * The steward's dashboard: over the sheet, the count of PENDING claims, of REVIEW claims and of
 * overdue claims that count (as the overdue rollup counts them). A user who is not a steward —
 * neither given the role nor acting as one by a delegation covering the sheet's today — sees the
 * three cells empty. The settings (and so the user's role), the claims and the overdue rollup
 * are all read as of the screen's as-of date when one is set, so the dashboard then shows the
 * counts as they stood then, for the role the user had then.
 */
function Dashboard({ sheetId, user }: { sheetId: string; user: string }) {
  const settings = useSettings(sheetId).data;
  const claims = useClaims(sheetId).data ?? [];
  const overdue = useSheetOverdue(sheetId, user);
  const role = settings?.roles.find((r) => nameKey(r.user) === nameKey(user))?.role;
  const today = useSheetToday(sheetId, user);
  const delegations = useDelegations(sheetId).data ?? [];
  const delegated =
    today !== '' && delegations.some((d) => nameKey(d.user) === nameKey(user) && d.from <= today && today <= d.to);
  const steward = role?.toLowerCase() === 'steward' || delegated;
  return (
    <section data-testid="steward-dashboard">
      <span>
        Pending: <strong data-testid="dash-pending-count">{steward ? statusCount(claims, 'PENDING') : ''}</strong>
      </span>{' '}
      <span>
        In review: <strong data-testid="dash-review-count">{steward ? statusCount(claims, 'REVIEW') : ''}</strong>
      </span>{' '}
      <span>
        Overdue: <strong data-testid="dash-overdue-count">{steward ? overdue.count : ''}</strong>
      </span>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 2, Component: Dashboard });
