import { SheetBody } from '../../slots/defs/sheetBody';
import { personDueOf, useClaims } from '../claims/claims';
import { usePeople } from '../people/people';
import { useSettings } from '../access/access';
import { useSheetToday } from '../session/session';
import { fromHundredths, useRates } from '../rates/rates';
import { fixed, periodDueNow, usePeriods } from '../periods/periods';
import { Fig } from '../locale/Fig';
import { useCutTotals } from '../pools/pools';

/** The classic summary, shown beside the summary: per period, its due-total counting each claim by its status now
 *  (OPEN, PENDING and SETTLED count; a closed period shows the figure fixed when it closed), and the sheet's
 *  due-total with no trimming (everyone's due-total, as their row shows it, added up; an n/a one adds nothing). */
function ClassicSummary({ sheet }: { sheet: string }) {
  const claims = useClaims(sheet);
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const periods = usePeriods(sheet);
  const settings = useSettings(sheet);
  const cuts = useCutTotals(sheet);
  const today = useSheetToday();
  const loaded = claims.data && people.data && rates.data && settings.data && today;
  const late = settings.data ? { terms: settings.data.terms, today, pct: settings.data.latePct, policy: settings.data.policyDate, cap: settings.data.cap, caps: settings.data.caps, cuts } : undefined;
  const total = loaded
    ? fromHundredths((people.data ?? []).reduce((sum, p) => sum + (personDueOf(p, claims.data!, people.data!, rates.data,
        settings.data!.floor, late!) ?? 0n), 0n))
    : '';
  return (
    <section data-testid="classic-summary">
      <h2>Classic summary</h2>
      <table data-testid="classic-periods">
        <tbody>
          {(periods.data ?? []).map((p) => (
            <tr key={p.id}>
              <td>Period {p.name}</td>
              <td>
                Due{' '}
                <span data-testid={`classic-period-${p.name}-due-total`}><Fig>
                  {fixed(p) ? (p.closedTotal ?? '') : loaded ? periodDueNow(p, claims.data!, people.data!, rates.data,
                    settings.data!.floor, late!) : ''}
                </Fig></span>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <p>
        Due-total <span data-testid="classic-due-total"><Fig>{total}</Fig></span>
      </p>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 25.5, Component: ClassicSummary });
