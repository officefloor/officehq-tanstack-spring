import { SheetBody } from '../../slots/defs/sheetBody';
import { type Claim, counts, figure, useClaims } from '../claims/claims';
import { type Person, usePeople } from '../people/people';
import { fromHundredths, hundredths, NA, type Rate, useRates } from '../rates/rates';
import { type Period, usePeriods } from './periods';
import { PeriodForm } from './PeriodForm';

/** A period's due-total: the figures (as their rows show them) of the counting claims whose date
 *  falls in it, added up; a claim whose figure is n/a adds nothing. */
function periodDue(period: Period, claims: Claim[], people: Person[], rates: Rate[] | undefined): string {
  let sum = 0n;
  for (const c of claims) {
    if (!counts(c) || c.date < period.from || c.date > period.to) continue;
    const shown = figure(c, rates, people.find((p) => p.id === c.personId)?.grade);
    if (shown !== NA) sum += hundredths(shown);
  }
  return fromHundredths(sum);
}

/** The sheet's periods, each with its dates and due-total, and the form to add one. */
function Periods({ sheet }: { sheet: string }) {
  const periods = usePeriods(sheet);
  const claims = useClaims(sheet);
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const loaded = claims.data && people.data && rates.data;
  return (
    <section data-testid="periods">
      <h2>Periods</h2>
      <PeriodForm sheet={sheet} />
      {periods.isError && <p data-testid="periods-error">Could not load the periods.</p>}
      <table data-testid="periods-list">
        <tbody>
          {(periods.data ?? []).map((p) => (
            <tr key={p.id} data-testid={`period-row-${p.name}`}>
              <td data-testid="period-name">{p.name}</td>
              <td data-testid="period-from">{p.from}</td>
              <td data-testid="period-to">{p.to}</td>
              <td>
                Due <span data-testid="period-due-total">{loaded ? periodDue(p, claims.data!, people.data!, rates.data) : ''}</span>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 6, Component: Periods });
