import { useGradeCodes } from '../grades/grades';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useSheetToday } from '../session/session';
import { NA, rateOf, useRates, useWithdrawRate } from './rates';
import { RateForm } from './RateForm';
import { RatePreview } from './RatePreview';
import { Fig } from '../locale/Fig';

/** Per grade, the rate in force on the sheet's today; per grade and month of today's calendar year,
 *  the rate in force on the month's first day; every rate set, with its from-date and to-date; and the
 *  form to set one. */
function Rates({ sheet }: { sheet: string }) {
  const grades = useGradeCodes(sheet);
  const rates = useRates(sheet);
  const today = useSheetToday();
  const withdraw = useWithdrawRate(sheet);
  // the rate calendar: each month (YYYY-MM) of the calendar year of the sheet's today
  const year = today.slice(0, 4);
  const months = year === '' ? [] : Array.from({ length: 12 }, (_, i) => `${year}-${String(i + 1).padStart(2, '0')}`);
  return (
    <section data-testid="rates">
      <h2>Rates</h2>
      <RateForm sheet={sheet} withdraw={withdraw} />
      <RatePreview sheet={sheet} />
      {rates.isError && <p data-testid="rates-error">Could not load the rates.</p>}
      <table data-testid="rates-current">
        <tbody>
          {grades.map((g) => (
            <tr key={g} data-testid={`rate-grade-${g}`}>
              <td>{g}</td>
              <td>
                In force today <span data-testid={`rate-current-${g}`}><Fig>{rateOf(rates.data, g, today) ?? NA}</Fig></span>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <table data-testid="rates-calendar">
        <thead>
          <tr>
            <th>Grade</th>
            {months.map((m) => (
              <th key={m}>{m}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {grades.map((g) => (
            <tr key={g} data-testid={`rate-calendar-${g}`}>
              <td>{g}</td>
              {months.map((m) => (
                <td key={m} data-testid={`rate-month-${g}-${m}`}>
                  <Fig>{rateOf(rates.data, g, `${m}-01`) ?? NA}</Fig>
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
      <table data-testid="rates-list">
        <tbody>
          {(rates.data ?? []).filter((r) => (r.level ?? 0) === 0).map((r) => (
            <tr key={`${r.grade}-${r.from ?? 'start'}`} data-testid={`rate-row-${r.grade}-${r.from ?? 'start'}`}>
              <td>{r.grade}</td>
              <td data-testid="rate-from">{r.from ?? 'from the start'}</td>
              <td data-testid="rate-to">{r.to ?? ''}</td>
              <td data-testid="rate-pct"><Fig>{r.pct}</Fig></td>
              <td>
                v<span data-testid="rate-version"><Fig>{r.version}</Fig></span>
              </td>
              <td>
                <button
                  type="button"
                  data-testid="rate-withdraw"
                  disabled={withdraw.isPending}
                  onClick={() => {
                    withdraw.reset();
                    withdraw.mutate({ grade: r.grade, from: r.from });
                  }}
                >
                  Withdraw
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 5, Component: Rates });
