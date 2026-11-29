import { HomePage } from '../../slots/defs/homePage';
import { useSheetFigures } from '../header/header.slot';
import { useMyRole } from '../settings/settings';

// The steward's dashboard: how many claims on the sheet are PENDING, how many are in REVIEW, and how many are overdue
// and count (as the roll-up's overdue count) — shown only to a user who is a steward (by delegation too); the cells are
// empty for anyone else. Under an as-of date, the counts as they stood then, for the role the user had then.
function StewardDashboard({ sheet }: { sheet: string }) {
  const role = useMyRole(sheet).data?.role;
  const { claims, overdue, loaded } = useSheetFigures(sheet);
  const shown = role === 'steward' && loaded;
  const cell = (n: number) => (shown ? String(n) : '');
  return (
    <section data-testid="dashboard">
      Steward dashboard — Pending: <strong data-testid="dash-pending-count">{cell(claims.filter((c) => c.status === 'PENDING').length)}</strong>
      {' · '}Review: <strong data-testid="dash-review-count">{cell(claims.filter((c) => c.status === 'REVIEW').length)}</strong>
      {' · '}Overdue: <strong data-testid="dash-overdue-count">{cell(overdue.count)}</strong>
    </section>
  );
}

export const contribution = HomePage.fill({ order: -90, Component: StewardDashboard });
