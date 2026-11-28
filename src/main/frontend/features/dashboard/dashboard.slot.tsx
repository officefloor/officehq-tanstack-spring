import { useQuery } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { getJson, getJsonLive } from '../../api/http';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { useCurrentSheet } from '../session/session';
import { useMyRole } from '../roles/roles';
import { useClaims } from '../claims/claims';
import type { Claim } from '../claims/claims';
import type { Person } from '../people/people';
import type { Rate } from '../rates/rates';
import { lateOf } from '../sheet/sheet';
import type { SheetInfo } from '../sheet/sheet';
import { sheetOverdueOf, useSheetOverdue } from '../overdue/overdue.slot';

// The steward's dashboard: over the sheet and all its descendants (a sheet's children are the
// sheets naming it as their parent), how many claims are PENDING (a steward's approval), how many in
// REVIEW, and how many claims that count are overdue — each sheet's as its own screen counts them
// (with its own today and settings), added up. Shown to a steward of this sheet only (by role or a
// delegation in force); anyone else sees the cells empty. Under an as-of date every figure, and the
// user's role, is as it stood then: every sheet of the tree as it stood at the end of that day.

type Counts = { pending: number; review: number; overdue: number };

const sheetPath = (id: string) => `/api/sheets/${encodeURIComponent(id)}`;

function countsOf(claims: Claim[], overdue: string): Counts {
  return {
    pending: claims.filter((c) => c.status === 'PENDING').length,
    review: claims.filter((c) => c.status === 'REVIEW').length,
    overdue: Number(overdue),
  };
}

/** One descendant's counts, read now or as of this screen's as-of date (the request carries it). */
async function descendantCounts(id: string): Promise<Counts> {
  const [info, people, claims, rates] = await Promise.all([
    getJson<SheetInfo>(sheetPath(id)),
    getJson<Person[]>(`${sheetPath(id)}/people`),
    getJson<Claim[]>(`${sheetPath(id)}/claims`),
    getJson<Rate[]>(`${sheetPath(id)}/rates`),
  ]);
  const late = lateOf(info);
  const o = sheetOverdueOf(people, { claims, rates, today: info.today, floor: info.floor, terms: info.terms, late });
  return countsOf(claims, o.count);
}

/** The descendants' counts, kept under the sheet's key so re-loading the sheet re-reads them. */
function useDescendantCounts(enabled: boolean) {
  const [sheet] = useCurrentSheet();
  const [asOf] = useSearchParam('asof', asString);
  return useQuery({
    queryKey: ['sheet', sheet, 'dashboard', asOf] as const,
    queryFn: async () => {
      const ids = await getJsonLive<string[]>(`${sheetPath(sheet)}/descendants`);
      return Promise.all(ids.map(descendantCounts));
    },
    enabled: enabled && sheet !== '',
  });
}

function Dashboard() {
  const role = useMyRole();
  const claims = useClaims();
  const overdue = useSheetOverdue();
  const descendants = useDescendantCounts(role === 'steward');
  const steward = role === 'steward' && claims.isSuccess && overdue.count !== '' && descendants.isSuccess;
  const all = steward ? [countsOf(claims.data!, overdue.count), ...descendants.data!] : [];
  const sum = (k: keyof Counts) => (steward ? String(all.reduce((n, c) => n + c[k], 0)) : '');
  return (
    <section data-testid="dashboard">
      <h2>Steward's dashboard</h2>
      <table>
        <tbody>
          <tr>
            <th>Pending</th>
            <td data-testid="dash-pending-count">{sum('pending')}</td>
          </tr>
          <tr>
            <th>In review</th>
            <td data-testid="dash-review-count">{sum('review')}</td>
          </tr>
          <tr>
            <th>Overdue</th>
            <td data-testid="dash-overdue-count">{sum('overdue')}</td>
          </tr>
        </tbody>
      </table>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 19, Component: Dashboard });
