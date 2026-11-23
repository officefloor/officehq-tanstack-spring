import { useEffect, useState } from 'react';
import { useIsFetching, useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useClaims } from '../claims/claims';
import { useDelegations } from '../delegation/delegation';
import { useSheetToday } from '../sheet/sheetToday';
import { useSettings } from '../roles/roles';
import { statusCount } from '../summary/summary.slot';
import { useSheetOverdue } from '../terms/terms.slot';

/** Names are compared trimmed and ignoring case. */
const nameKey = (name: string) => name.trim().toLowerCase();

/** The dashboard counts over the sheet's descendants, the sheet itself left out. */
type DescendantCounts = { pending: number; review: number; overdue: number };

const isDashboard = (key: readonly unknown[]) => key[0] === 'sheet' && key[2] === 'dashboard';

/**
 * The dashboard counts over the sheet's descendants (the sheets naming it as their parent, theirs,
 * and so on), the sheet itself left out; read from the server (with the screen's as-of date, if
 * any) and re-read each time the sheet's other reads settle, so they follow every change made on
 * this screen and every re-load of the sheet.
 */
function useDescendantCounts(sheetId: string): DescendantCounts | undefined {
  const fetching = useIsFetching({
    predicate: (q) => q.queryKey[0] === 'sheet' && !isDashboard(q.queryKey),
  });
  const [round, setRound] = useState(0);
  useEffect(() => {
    if (fetching === 0) setRound((r) => r + 1);
  }, [fetching]);
  return useQuery({
    queryKey: ['sheet', sheetId, 'dashboard', round],
    queryFn: () => getJson<DescendantCounts>(`/api/sheets/${encodeURIComponent(sheetId)}/dashboard`),
    placeholderData: (prev, prevQuery) => (prevQuery?.queryKey[1] === sheetId ? prev : undefined),
  }).data;
}

/**
 * The steward's dashboard: over the sheet and all its descendants, the count of PENDING claims, of REVIEW claims and of
 * overdue claims that count (as the overdue rollup counts them). The sheet's own counts are taken
 * from its lists on screen; its descendants' are added from the server. A user who is not a steward —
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
  const below = useDescendantCounts(sheetId);
  const shown = (own: number, more: number | undefined) => (!steward || below === undefined ? '' : own + more!);
  return (
    <section data-testid="steward-dashboard">
      <span>
        Pending: <strong data-testid="dash-pending-count">{shown(statusCount(claims, 'PENDING'), below?.pending)}</strong>
      </span>{' '}
      <span>
        In review: <strong data-testid="dash-review-count">{shown(statusCount(claims, 'REVIEW'), below?.review)}</strong>
      </span>{' '}
      <span>
        Overdue: <strong data-testid="dash-overdue-count">{shown(overdue.count, below?.overdue)}</strong>
      </span>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 2, Component: Dashboard });
