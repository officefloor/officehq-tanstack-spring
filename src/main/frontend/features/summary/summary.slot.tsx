import { useGradeCodes } from '../grades/grades';
import { SheetBody } from '../../slots/defs/sheetBody';
import { type ClaimStatus, claimMonths, reviewLate, pendingLate, isActive, monthDue, personDueOf, tagDue, useClaims, useTags } from '../claims/claims';
import { usePeople } from '../people/people';
import { useSettings } from '../access/access';
import { useSheetToday } from '../session/session';
import { fromHundredths, hundredths, useRates } from '../rates/rates';
import { fixed, periodDue, usePeriods } from '../periods/periods';
import { useVoidReasons } from '../voidReasons/voidReasons';
import { Fig } from '../locale/Fig';
import { useCutTotals } from '../pools/pools';

/** Every status a claim can be in, as the summary lists them. */
const STATUSES: ClaimStatus[] = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'REVIEW'];

/** The sheet's summary, worked out from the same figures the lists show: per grade, the people on it
 *  today (retired people excluded), their due-totals added up (an n/a due-total adds nothing) and how many of them are active; per
 *  period, its due-total and its change from the period before it by from-date (none for the earliest); per tag ever used on the sheet, its due-total; per status, how many claims are in it; per void reason on the list,
 *  how many VOID claims were voided with it; per calendar month any claim is dated in, its due-total. */
function Summary({ sheet }: { sheet: string }) {
  const grades = useGradeCodes(sheet);
  const claims = useClaims(sheet);
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const periods = usePeriods(sheet);
  const tags = useTags(sheet);
  const voidReasons = useVoidReasons(sheet);
  const settings = useSettings(sheet);
  const cuts = useCutTotals(sheet);
  const today = useSheetToday();
  const loaded = claims.data && people.data && rates.data && settings.data && today;
  const late = settings.data ? { terms: settings.data.terms, today, pct: settings.data.latePct, policy: settings.data.policyDate, cap: settings.data.cap, caps: settings.data.caps, cuts } : undefined;
  return (
    <section data-testid="summary">
      <h2>Summary</h2>
      <table data-testid="summary-grades">
        <tbody>
          {grades.map((g) => {
            const on = (people.data ?? []).filter((p) => !p.retired && p.grade === g);
            const due = loaded
              ? fromHundredths(on.reduce((sum, p) => sum + (personDueOf(p, claims.data!, people.data!, rates.data,
                  settings.data!.floor, late!) ?? 0n), 0n))
              : '';
            return (
              <tr key={g}>
                <td>Grade {g}</td>
                <td>People <span data-testid={`summary-grade-${g}-count`}><Fig>{people.data ? on.length : ''}</Fig></span></td>
                <td>Due <span data-testid={`summary-grade-${g}-due-total`}><Fig>{due}</Fig></span></td>
                <td>
                  Active{' '}
                  <span data-testid={`summary-grade-${g}-active`}><Fig>
                    {loaded ? on.filter((p) => isActive(p.id, claims.data!, people.data, today)).length : ''}
                  </Fig></span>
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
      <table data-testid="summary-periods">
        <tbody>
          {(() => {
            const list = periods.data ?? [];
            const dueOfPeriod = (p: (typeof list)[number]) =>
              fixed(p) ? (p.closedTotal ?? '') : loaded ? periodDue(p, claims.data!, people.data!, rates.data,
                settings.data!.floor, late!) : '';
            const dues = new Map(list.map((p) => [p.id, dueOfPeriod(p)]));
            // the period before each one, by from-date
            const byFrom = [...list].sort((a, b) => a.from.localeCompare(b.from) || a.id - b.id);
            const change = new Map<number, string>();
            byFrom.forEach((p, i) => {
              const prev = i > 0 ? dues.get(byFrom[i - 1].id) ?? '' : '';
              const cur = dues.get(p.id) ?? '';
              change.set(p.id, i > 0 && prev !== '' && cur !== '' ? fromHundredths(hundredths(cur) - hundredths(prev)) : '');
            });
            return list.map((p) => (
              <tr key={p.id}>
                <td>Period {p.name}</td>
                <td>
                  Due <span data-testid={`summary-period-${p.name}-due-total`}><Fig>{dues.get(p.id)}</Fig></span>
                </td>
                <td>
                  Change <span data-testid={`summary-period-${p.name}-change`}><Fig>{change.get(p.id)}</Fig></span>
                </td>
              </tr>
            ));
          })()}
        </tbody>
      </table>
      <table data-testid="summary-tags">
        <tbody>
          {(tags.data ?? []).map((t) => (
            <tr key={t}>
              <td>Tag {t}</td>
              <td>
                Due{' '}
                <span data-testid={`tag-${t}-due-total`}><Fig>
                  {loaded ? tagDue(t, claims.data!, people.data!, rates.data, settings.data!.floor, late!) : ''}
                </Fig></span>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <table data-testid="summary-months">
        <tbody>
          {claimMonths(claims.data ?? []).map((m) => (
            <tr key={m}>
              <td>Month {m}</td>
              <td>
                Due{' '}
                <span data-testid={`month-${m}-due-total`}><Fig>
                  {loaded ? monthDue(m, claims.data!, people.data!, rates.data, settings.data!.floor, late!) : ''}
                </Fig></span>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <table data-testid="summary-statuses">
        <tbody>
          {STATUSES.map((s) => (
            <tr key={s}>
              <td>{s}</td>
              <td>
                <span data-testid={`summary-status-${s}-count`}><Fig>
                  {claims.data ? claims.data.filter((c) => c.status === s).length : ''}
                </Fig></span>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <table data-testid="summary-review-late">
        <tbody>
          <tr>
            <td>Review late</td>
            <td>
              <span data-testid="summary-review-late-count"><Fig>
                {claims.data && settings.data && today ? claims.data.filter((c) => reviewLate(c, settings.data!.reviewSla, today)).length : ''}
              </Fig></span>
            </td>
          </tr>
        </tbody>
      </table>
      <table data-testid="summary-pending-late">
        <tbody>
          <tr>
            <td>Pending late</td>
            <td>
              <span data-testid="summary-pending-late-count"><Fig>
                {claims.data && settings.data && today ? claims.data.filter((c) => pendingLate(c, settings.data!.pendingSla, today)).length : ''}
              </Fig></span>
            </td>
          </tr>
        </tbody>
      </table>
      <table data-testid="summary-void-reasons">
        <tbody>
          {(voidReasons.data ?? []).map((r) => (
            <tr key={r}>
              <td>Voided: {r}</td>
              <td>
                <span data-testid={`summary-void-${r}-count`}><Fig>
                  {claims.data ? claims.data.filter((c) => c.status === 'VOID' && c.voidReason === r).length : ''}
                </Fig></span>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 25, Component: Summary });
