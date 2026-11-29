import { HomePage } from '../../slots/defs/homePage';
import { useTreeFigures } from '../consolidated/consolidated.slot';
import { useMyRole } from '../settings/settings';

// The steward's dashboard, over the sheet and all its descendants: how many claims of the tree are PENDING, how many
// are in REVIEW, and how many are overdue and count (each sheet's roll-up overdue count, added up) — shown only to a
// user who is a steward of the loaded sheet (by delegation too); the cells are empty for anyone else. Under an as-of
// date, the counts as they stood then, for the role the user had then.
function StewardDashboard({ sheet }: { sheet: string }) {
  const role = useMyRole(sheet).data?.role;
  const { sum, probes } = useTreeFigures(sheet);
  const shown = role === 'steward' && sum !== undefined;
  const cell = (n: number | undefined) => (shown && n !== undefined ? String(n) : '');
  return (
    <section data-testid="dashboard">
      {probes}
      Steward dashboard — Pending: <strong data-testid="dash-pending-count">{cell(sum?.statuses.PENDING)}</strong>
      {' · '}Review: <strong data-testid="dash-review-count">{cell(sum?.statuses.REVIEW)}</strong>
      {' · '}Overdue: <strong data-testid="dash-overdue-count">{cell(sum?.overdueCount)}</strong>
    </section>
  );
}

export const contribution = HomePage.fill({ order: -90, Component: StewardDashboard });
