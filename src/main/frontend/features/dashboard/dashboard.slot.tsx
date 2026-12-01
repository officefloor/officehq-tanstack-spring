import { SheetBody } from '../../slots/defs/sheetBody';
import { useMyRole } from '../access/access';
import { useConsolidated } from '../consolidated/consolidated';
import { Fig } from '../locale/Fig';

/** The steward's dashboard: over the sheet and all its descendants (the sheets naming it as their
 *  parent, and theirs, on down), how many claims are PENDING (waiting for a steward's approval), how
 *  many are in REVIEW, and how many overdue claims count (as each sheet's overdue count works them
 *  out). Shown only to a user who is a steward of the open sheet (by role or by a delegation holding
 *  the sheet's today); anyone else sees the cells empty. Under an as-of date, every figure, and the
 *  role, are as they stood then. */
function StewardDashboard({ sheet }: { sheet: string }) {
  const role = useMyRole(sheet);
  const tree = useConsolidated(sheet);
  const steward = role.data?.role === 'steward';
  const data = steward && tree.data && !tree.isPlaceholderData ? tree.data : undefined;
  const count = (status: string) => (data ? (data.statusCounts[status] ?? 0) : '');
  return (
    <section data-testid="steward-dashboard">
      Pending <strong data-testid="dash-pending-count"><Fig>{count('PENDING')}</Fig></strong>{' '}
      In review <strong data-testid="dash-review-count"><Fig>{count('REVIEW')}</Fig></strong>{' '}
      Overdue <strong data-testid="dash-overdue-count"><Fig>{data ? data.overdueCount : ''}</Fig></strong>
      {role.isError && <p data-testid="dash-error">Could not load your role.</p>}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 0.2, Component: StewardDashboard });
