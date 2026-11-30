import { SheetBody } from '../../slots/defs/sheetBody';
import { type Late, overdueTotals, useClaims } from '../claims/claims';
import { usePeople } from '../people/people';
import { useMyRole, useSettings } from '../access/access';
import { useSheetToday } from '../session/session';
import { useRates } from '../rates/rates';
import { Fig } from '../locale/Fig';

/** The steward's dashboard: over the sheet, how many claims are PENDING (waiting for a steward's
 *  approval), how many are in REVIEW, and how many overdue claims count (as the sheet's overdue count
 *  works them out). Shown only to a user who is a steward (by role or by a delegation holding the
 *  sheet's today); anyone else sees the cells empty. Under an as-of date, every figure, and the role,
 *  are as they stood then. */
function StewardDashboard({ sheet }: { sheet: string }) {
  const role = useMyRole(sheet);
  const claims = useClaims(sheet);
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const settings = useSettings(sheet);
  const today = useSheetToday();
  const steward = role.data?.role === 'steward';
  const loaded = steward && claims.data && people.data && rates.data && today && settings.data;
  const lateOn: Late | undefined = settings.data
    ? { terms: settings.data.terms, today, pct: settings.data.latePct, policy: settings.data.policyDate, cap: settings.data.cap } : undefined;
  const late = loaded ? overdueTotals(claims.data!, people.data!, rates.data, today, settings.data!.floor, lateOn!) : undefined;
  const count = (status: string) => (loaded ? claims.data!.filter((c) => c.status === status).length : '');
  return (
    <section data-testid="steward-dashboard">
      Pending <strong data-testid="dash-pending-count"><Fig>{count('PENDING')}</Fig></strong>{' '}
      In review <strong data-testid="dash-review-count"><Fig>{count('REVIEW')}</Fig></strong>{' '}
      Overdue <strong data-testid="dash-overdue-count"><Fig>{late ? late.count : ''}</Fig></strong>
      {role.isError && <p data-testid="dash-error">Could not load your role.</p>}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 0.2, Component: StewardDashboard });
