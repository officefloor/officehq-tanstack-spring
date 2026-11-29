import { SheetBody } from '../../slots/defs/sheetBody';
import { GRADES } from '../people/people';
import { NA, rateOf, useRates } from './rates';
import { RateForm } from './RateForm';

/** The sheet's rate for each grade, and the form to set one. */
function Rates({ sheet }: { sheet: string }) {
  const rates = useRates(sheet);
  return (
    <section data-testid="rates">
      <h2>Rates</h2>
      <RateForm sheet={sheet} />
      {rates.isError && <p data-testid="rates-error">Could not load the rates.</p>}
      <table data-testid="rates-list">
        <tbody>
          {GRADES.map((g) => {
            const pct = rateOf(rates.data, g);
            return (
              <tr key={g} data-testid={pct === undefined ? `rate-grade-${g}` : `rate-row-${g}-start`}>
                <td>{g}</td>
                {/* a set rate's row carries its percent as rate-pct; every grade shows rate-current */}
                <td data-testid={pct === undefined ? undefined : 'rate-pct'}>
                  <span data-testid={`rate-current-${g}`}>{pct ?? NA}</span>
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 5, Component: Rates });
