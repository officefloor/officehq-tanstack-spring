import { SheetBody } from '../../slots/defs/sheetBody';
import { type Claim, counts, figure, type Late, live, useClaims } from '../claims/claims';
import { type Person, usePeople } from '../people/people';
import { useSettings } from '../access/access';
import { useSheetToday } from '../session/session';
import { fromHundredths, hundredths, NA, type Rate, useRates } from '../rates/rates';
import { type Period, useClosePeriod, usePeriods, useReopenPeriod } from './periods';
import { PeriodForm } from './PeriodForm';

/** A period's due-total: the dues (as their rows show them, late charges and all) of the counting claims whose date
 *  falls in it, added up; a claim whose figure is n/a adds nothing. */
function periodDue(period: Period, claims: Claim[], people: Person[], rates: Rate[] | undefined, floor: string,
  late: Late): string {
  let sum = 0n;
  for (const c of live(claims, people)) {
    if (!counts(c) || c.date < period.from || c.date > period.to) continue;
    const shown = figure(c, rates, people.find((p) => p.id === c.personId)?.grades, floor, late);
    if (shown !== NA) sum += hundredths(shown);
  }
  return fromHundredths(sum);
}

/** A period's row: its dates, its due-total (fixed once closed), whether it is closed and the buttons that close and reopen it. */
function PeriodRow({ sheet, period: p, due }: { sheet: string; period: Period; due: string }) {
  const close = useClosePeriod(sheet, p.id);
  const reopen = useReopenPeriod(sheet, p.id);
  return (
    <tr data-testid={`period-row-${p.name}`}>
      <td data-testid="period-name">{p.name}</td>
      <td data-testid="period-from">{p.from}</td>
      <td data-testid="period-to">{p.to}</td>
      <td>
        Due <span data-testid="period-due-total">{p.closed ? p.closedTotal : due}</span>
      </td>
      <td>
        Closed <span data-testid="period-closed">{p.closed ? 'yes' : 'no'}</span>
      </td>
      <td>
        <button
          type="button"
          data-testid="period-close"
          disabled={close.isPending || reopen.isPending}
          onClick={() => {
            reopen.reset();
            close.reset();
            close.mutate();
          }}
        >
          Close
        </button>
        <button
          type="button"
          data-testid="period-reopen"
          disabled={close.isPending || reopen.isPending}
          onClick={() => {
            close.reset();
            reopen.reset();
            reopen.mutate();
          }}
        >
          Reopen
        </button>
        {close.isError && <p data-testid="period-error">Could not close the period: it is already closed.</p>}
        {reopen.isError && (
          <p data-testid="period-error">
            Could not reopen the period: only a steward can reopen it, and only once it is closed.
          </p>
        )}
      </td>
    </tr>
  );
}

/** The sheet's periods, each with its dates and due-total, and the form to add one. */
function Periods({ sheet }: { sheet: string }) {
  const periods = usePeriods(sheet);
  const claims = useClaims(sheet);
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const settings = useSettings(sheet);
  const today = useSheetToday();
  const loaded = claims.data && people.data && rates.data && settings.data && today;
  return (
    <section data-testid="periods">
      <h2>Periods</h2>
      <PeriodForm sheet={sheet} />
      {periods.isError && <p data-testid="periods-error">Could not load the periods.</p>}
      <table data-testid="periods-list">
        <tbody>
          {(periods.data ?? []).map((p) => (
            <PeriodRow
              key={p.id}
              sheet={sheet}
              period={p}
              due={loaded ? periodDue(p, claims.data!, people.data!, rates.data, settings.data!.floor,
                { terms: settings.data!.terms, today, pct: settings.data!.latePct }) : ''}
            />
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 6, Component: Periods });
