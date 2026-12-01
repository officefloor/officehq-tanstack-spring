import { SheetBody } from '../../slots/defs/sheetBody';
import { useClaims } from '../claims/claims';
import { usePeople } from '../people/people';
import { useSettings } from '../access/access';
import { useSheetToday } from '../session/session';
import { useRates } from '../rates/rates';
import { fiscalYearOf, fixed, type Period, periodClaimsCount, periodDue, useClosePeriod, useLockPeriod, usePeriods, useReopenPeriod, useSoftClosePeriod, useUnlockPeriod } from './periods';
import { PeriodForm } from './PeriodForm';
import { GeneratePeriods } from './GeneratePeriods';
import { Rollover } from './Rollover';
import { Fig } from '../locale/Fig';

/** A period's row: its dates, its due-total (fixed once closed or soft-closed), its count of claims (VOID and DELETED left out), whether it is closed (or soft), whether it is locked and the buttons that close, soft-close, reopen, lock and unlock it. */
function PeriodRow({ sheet, period: p, due, count, fiscalStart }: { sheet: string; period: Period; due: string; count: string; fiscalStart: number | null }) {
  const close = useClosePeriod(sheet, p.id);
  const reopen = useReopenPeriod(sheet, p.id);
  const soft = useSoftClosePeriod(sheet, p.id);
  const lock = useLockPeriod(sheet, p.id);
  const unlock = useUnlockPeriod(sheet, p.id);
  const pending = close.isPending || reopen.isPending || soft.isPending || lock.isPending || unlock.isPending;
  const resetAll = () => {
    close.reset();
    reopen.reset();
    soft.reset();
    lock.reset();
    unlock.reset();
  };
  return (
    <tr data-testid={`period-row-${p.name}`}>
      <td data-testid="period-name">{p.name}</td>
      <td data-testid="period-from">{p.from}</td>
      <td data-testid="period-to">{p.to}</td>
      <td data-testid="period-fy"><Fig>{fiscalStart === null ? '' : fiscalYearOf(p.from, fiscalStart)}</Fig></td>
      <td>
        Cap <span data-testid="period-cap"><Fig>{p.cap == null ? '' : String(p.cap)}</Fig></span>
      </td>
      <td>
        Due <span data-testid="period-due-total"><Fig>{fixed(p) ? p.closedTotal : due}</Fig></span>
      </td>
      <td>
        Claims <span data-testid="period-claims-count"><Fig>{count}</Fig></span>
      </td>
      <td>
        Closed <span data-testid="period-closed"><Fig>{p.closed ? 'yes' : p.softClosed ? 'soft' : 'no'}</Fig></span>
      </td>
      <td>
        Locked <span data-testid="period-locked"><Fig>{p.locked ? 'yes' : 'no'}</Fig></span>
      </td>
      <td>
        <button
          type="button"
          data-testid="period-close"
          disabled={pending}
          onClick={() => {
            resetAll();
            close.mutate();
          }}
        >
          Close
        </button>
        <button
          type="button"
          data-testid="period-soft-close"
          disabled={pending}
          onClick={() => {
            resetAll();
            soft.mutate();
          }}
        >
          Soft close
        </button>
        <button
          type="button"
          data-testid="period-reopen"
          disabled={pending}
          onClick={() => {
            resetAll();
            reopen.mutate();
          }}
        >
          Reopen
        </button>
        <button
          type="button"
          data-testid="period-lock"
          disabled={pending}
          onClick={() => {
            resetAll();
            lock.mutate();
          }}
        >
          Lock
        </button>
        <button
          type="button"
          data-testid="period-unlock"
          disabled={pending}
          onClick={() => {
            resetAll();
            unlock.mutate();
          }}
        >
          Unlock
        </button>
        {close.isError && (
          <p data-testid="period-error">
            Could not close the period: your role may not close it, or it is already closed.
          </p>
        )}
        {soft.isError && (
          <p data-testid="period-error">
            Could not soft-close the period: your role may not close it, or it is already closed.
          </p>
        )}
        {reopen.isError && (
          <p data-testid="period-error">
            Could not reopen the period: your role may not reopen it, it is not closed, or it is locked.
          </p>
        )}
        {lock.isError && (
          <p data-testid="period-error">
            Could not lock the period: only a steward may lock it, and it must not be locked already.
          </p>
        )}
        {unlock.isError && (
          <p data-testid="period-error">
            Could not unlock the period: only a steward may unlock it, and it must be locked.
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
      <GeneratePeriods sheet={sheet} />
      <Rollover sheet={sheet} />
      {periods.isError && <p data-testid="periods-error">Could not load the periods.</p>}
      <table data-testid="periods-list">
        <tbody>
          {(periods.data ?? []).map((p) => (
            <PeriodRow
              key={p.id}
              sheet={sheet}
              period={p}
              count={claims.data ? String(periodClaimsCount(p, claims.data)) : ''}
              fiscalStart={settings.data ? Number(settings.data.fiscalStartMonth ?? '1') : null}
              due={loaded ? periodDue(p, claims.data!, people.data!, rates.data, settings.data!.floor,
                { terms: settings.data!.terms, today, pct: settings.data!.latePct, policy: settings.data!.policyDate }) : ''}
            />
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 6, Component: Periods });
