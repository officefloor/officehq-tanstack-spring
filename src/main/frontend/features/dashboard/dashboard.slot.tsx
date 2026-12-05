import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { sheetKey, useSheet } from '../sheet/sheetQuery';

/** The steward's dashboard counts; all null for a user who is not a steward. */
type Dashboard = { pending: number | null; review: number | null; overdue: number | null };

// Kept under the sheet's key, so (re-)loading the sheet or any change to it re-reads it from the store.
const dashboardKey = (sheetId: string, user: string) => [...sheetKey(sheetId), 'dashboard', user] as const;

function useDashboard(sheetId: string, user: string, enabled: boolean) {
  return useQuery({
    queryKey: dashboardKey(sheetId, user),
    queryFn: () => getJson<Dashboard>(`/api/sheets/${encodeURIComponent(sheetId)}/dashboard`, user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

const shown = (n: number | null | undefined) => (n === null || n === undefined ? '' : String(n));

// The steward's dashboard: PENDING, REVIEW and overdue counts over the sheet and all its descendants. Empty cells for anyone
// who is not a steward (under an as-of date: who was not one then).
function StewardDashboard() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const dash = useDashboard(sheetId, user, sheet.isSuccess);

  if (!user || !sheet.data) return null;
  const d = dash.data;
  return (
    <section data-testid="steward-dashboard">
      Pending: <strong data-testid="dash-pending-count">{shown(d?.pending)}</strong>{' '}
      In review: <strong data-testid="dash-review-count">{shown(d?.review)}</strong>{' '}
      Overdue: <strong data-testid="dash-overdue-count">{shown(d?.overdue)}</strong>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 23, Component: StewardDashboard });
