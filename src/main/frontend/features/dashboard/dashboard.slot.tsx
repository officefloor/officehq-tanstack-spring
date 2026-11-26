import { useCallback, useEffect, useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useClaims } from '../claims/useClaims';
import { useSheetTotals, useStatusCounts } from '../claims/useSheetTotals';
import { useDescendants } from '../consolidated/useDescendants';
import { usePeople } from '../people/usePeople';
import { useRates } from '../rates/useRates';
import { isStewardOn, useDelegations, useRoles } from '../roles/useRoles';
import { useSettings } from '../settings/useSettings';
import { useSheet, useSheetToday } from '../sheet/useSheet';

/** One sheet's own dashboard counts: its PENDING and REVIEW claims, and its overdue count. */
type Counts = { pending: number; review: number; overdue: number };

/** One sheet's own counts, worked out by the same code as the figures they repeat, once everything is read. */
function useOwnCounts(sheetId: string): Counts | undefined {
  const people = usePeople(sheetId).data;
  const claims = useClaims(sheetId).data;
  const rates = useRates(sheetId).data;
  const settings = useSettings(sheetId).data;
  const sheet = useSheet(sheetId).data;
  const byStatus = useStatusCounts(sheetId);
  const { overdueCount } = useSheetTotals(sheetId);
  const ready = people !== undefined && claims !== undefined && rates !== undefined
    && settings !== undefined && sheet !== undefined;
  if (!ready) return undefined;
  return { pending: byStatus.PENDING, review: byStatus.REVIEW, overdue: overdueCount };
}

const sameCounts = (a: Counts, b: Counts) => a.pending === b.pending && a.review === b.review && a.overdue === b.overdue;

/** Reads a descendant sheet's own counts and reports them; shows nothing. */
function DescendantCounts({ sheetId, report }: { sheetId: string; report: (id: string, c: Counts | undefined) => void }) {
  const c = useOwnCounts(sheetId);
  useEffect(() => {
    report(sheetId, c);
  }, [sheetId, c, report]);
  useEffect(() => () => report(sheetId, undefined), [sheetId, report]);
  return null;
}

/**
 * The steward's dashboard: over the sheet and all its descendants (the sheets naming it as their parent,
 * their children, and so on), how many claims are PENDING, how many in REVIEW, and how many overdue
 * claims count — each sheet's figure worked out by the same code as the figure it repeats (with that
 * sheet's own today), added up. Blank to a user who is not a steward of the sheet shown (given the role,
 * or under a delegation covering the sheet's today), and blank until every sheet of the tree is read.
 * Under an as-of date every read is as of then, so the counts, and the role, are as they stood then.
 */
function Dashboard({ sheetId, user }: { sheetId: string; user: string }) {
  const roles = useRoles(sheetId);
  const delegations = useDelegations(sheetId);
  const today = useSheetToday(sheetId);
  const own = useOwnCounts(sheetId);
  const descendants = useDescendants(sheetId).data;
  const [reported, setReported] = useState<Record<string, Counts | undefined>>({});
  const report = useCallback((id: string, c: Counts | undefined) => {
    setReported((r) => {
      const was = r[id];
      if (was === c || (was && c && sameCounts(was, c))) return r;
      return { ...r, [id]: c };
    });
  }, []);
  const steward = roles.isSuccess && delegations.isSuccess
    && isStewardOn(roles.data, delegations.data, user, today);

  const all = own && descendants ? [own, ...descendants.map((id) => reported[id])] : [];
  const complete = all.length > 0 && all.every((c) => c !== undefined);
  const sum = complete
    ? (all as Counts[]).reduce((s, c) => ({
      pending: s.pending + c.pending, review: s.review + c.review, overdue: s.overdue + c.overdue,
    }), { pending: 0, review: 0, overdue: 0 })
    : undefined;
  const show = steward && sum !== undefined;
  return (
    <p data-testid="dashboard">
      {steward && (descendants ?? []).map((id) => <DescendantCounts key={id} sheetId={id} report={report} />)}
      Pending: <strong data-testid="dash-pending-count">{show ? sum.pending : ''}</strong>{' '}
      Review: <strong data-testid="dash-review-count">{show ? sum.review : ''}</strong>{' '}
      Overdue: <strong data-testid="dash-overdue-count">{show ? sum.overdue : ''}</strong>
    </p>
  );
}

export const contribution = SheetBody.fill({ order: -8, Component: Dashboard });
