import { SheetBody } from '../../slots/defs/sheetBody';
import { GRADES } from '../people/people';
import { useSheetToday } from '../session/session';
import { NA, rateOf, useRates } from './rates';
import { RateForm } from './RateForm';
import { RatePreview } from './RatePreview';
import { Fig } from '../locale/Fig';

/** Per grade, the rate in force on the sheet's today; every rate set, with its from-date and to-date; and the
 *  form to set one. */
function Rates({ sheet }: { sheet: string }) {
  const rates = useRates(sheet);
  const today = useSheetToday();
  return (
    <section data-testid="rates">
      <h2>Rates</h2>
      <RateForm sheet={sheet} />
      <RatePreview sheet={sheet} />
      {rates.isError && <p data-testid="rates-error">Could not load the rates.</p>}
      <table data-testid="rates-current">
        <tbody>
          {GRADES.map((g) => (
            <tr key={g} data-testid={`rate-grade-${g}`}>
              <td>{g}</td>
              <td>
                In force today <span data-testid={`rate-current-${g}`}><Fig>{rateOf(rates.data, g, today) ?? NA}</Fig></span>
              </td>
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
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 5, Component: Rates });
