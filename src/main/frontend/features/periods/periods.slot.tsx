import { Fragment, useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { SheetView } from '../../slots/defs/sheetView';
import { countsAtEnd, heldIdsOf, isOpen, statusAt, useClaims } from '../claims/useClaims';
import { gradeOn, usePeople } from '../people/usePeople';
import { hundredths, money, useClaimDue } from '../rates/useRates';
import { useAddPeriod, useClosePeriod, useGeneratePeriods, useLockPeriod, usePeriods, useReopenPeriod, useRollover, useSoftClosePeriod, useUndoRollover, type Period } from './usePeriods';
import { Fig } from '../locale/Fig';

/**
 * A person's due-total for a period in hundredths. While the period is open: the figures (as each
 * claim row shows them now) of their claims whose due-by falls in the period and that counted by the
 * status they had at the end of its last day, as their status logs record it (not deferred claims,
 * nor the unbound OPEN claims of people on hold); n/a ones add nothing. Once closed or soft-closed: the figure
 * fixed then (0.00 for a person added since).
 */
export function usePersonPeriodDueTotal(sheetId: string): (period: Period, personId: number) => bigint {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const dueOfClaim = useClaimDue(sheetId);
  const heldIds = heldIdsOf(people);
  return (period, personId) => {
    if ((period.closed || period.soft) && period.personTotals) {
      const fixed = period.personTotals[String(personId)];
      return fixed === undefined ? 0n : hundredths(fixed);
    }
    const person = people.find((p) => p.id === personId);
    return claims
      .filter(
        (c) => c.personId === personId && countsAtEnd(c, period.to, heldIds) && period.from <= c.dueBy && c.dueBy <= period.to,
      )
      .reduce((sum, c) => sum + (dueOfClaim(c, gradeOn(person, c.date)) ?? 0n), 0n);
  };
}

/**
 * A person's carried figure for a period in hundredths: the figures (as each claim row shows them now) of their
 * claims that count whose due-by falls in a period ending before this one starts, and that were still OPEN or
 * PENDING at the end of this period's last day, as their status logs record it (not deferred claims, nor the
 * unbound OPEN claims of people on hold); n/a ones add nothing; plus their opening balance for it. Once closed or soft-closed: the figure fixed then
 * (0.00 for a person added since); live again once reopened.
 */
export function usePersonPeriodCarried(sheetId: string): (period: Period, personId: number) => bigint {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const periods = usePeriods(sheetId).data ?? [];
  const dueOfClaim = useClaimDue(sheetId);
  const heldIds = heldIdsOf(people);
  return (period, personId) => {
    if ((period.closed || period.soft) && period.personCarried) {
      const fixed = period.personCarried[String(personId)];
      return fixed === undefined ? 0n : hundredths(fixed);
    }
    const earlier = periods.filter((q) => q.to < period.from);
    const person = people.find((p) => p.id === personId);
    const opening = period.personOpening?.[String(personId)];
    return claims
      .filter(
        (c) =>
          c.personId === personId &&
          earlier.some((q) => q.from <= c.dueBy && c.dueBy <= q.to) &&
          countsAtEnd(c, period.to, heldIds) &&
          isOpen({ status: statusAt(c, period.to) ?? '' }),
      )
      .reduce((sum, c) => sum + (dueOfClaim(c, gradeOn(person, c.date)) ?? 0n), opening ? hundredths(opening) : 0n);
  };
}

/** A period's due-total in hundredths: the sum of every person's due-total for it (fixed once closed). */
export function usePeriodDueTotal(sheetId: string): (period: Period) => bigint {
  const people = usePeople(sheetId).data ?? [];
  const personDue = usePersonPeriodDueTotal(sheetId);
  return (period) =>
    (period.closed || period.soft) && period.closedTotal !== null
      ? hundredths(period.closedTotal)
      : people.reduce((sum, p) => sum + personDue(period, p.id), 0n);
}

function PersonPeriodsHead({ sheetId }: { sheetId: string }) {
  const periods = usePeriods(sheetId).data ?? [];
  return (
    <>
      {periods.map((p) => (
        <Fragment key={p.id}>
          <th>Due {p.name}</th>
          <th>Carried {p.name}</th>
        </Fragment>
      ))}
    </>
  );
}

/** The person's due-total and carried figure for each period on the sheet. */
function PersonPeriods({ sheetId, personId }: { sheetId: string; personId: number }) {
  const periods = usePeriods(sheetId).data ?? [];
  const due = usePersonPeriodDueTotal(sheetId);
  const carried = usePersonPeriodCarried(sheetId);
  return (
    <>
      {periods.map((p) => (
        <Fragment key={p.id}>
          <td data-testid={`person-period-${p.name}-due-total`}>
            <Fig v={money(due(p, personId))} />
          </td>
          <td data-testid={`person-period-${p.name}-carried`}>
            <Fig v={money(carried(p, personId))} />
          </td>
        </Fragment>
      ))}
    </>
  );
}

/** One period's row: its dates, due-total (fixed once closed), closed yes/soft/no, locked yes/no and the close, soft-close, reopen, lock and unlock buttons. */
function PeriodRow({ sheetId, period, dueTotal }: { sheetId: string; period: Period; dueTotal: bigint }) {
  const close = useClosePeriod(sheetId, period.name);
  const closeOnce = useSubmitOnce(close);
  const softClose = useSoftClosePeriod(sheetId, period.name);
  const softCloseOnce = useSubmitOnce(softClose);
  const reopen = useReopenPeriod(sheetId, period.name);
  const reopenOnce = useSubmitOnce(reopen);
  const lock = useLockPeriod(sheetId, period.name, true);
  const lockOnce = useSubmitOnce(lock);
  const unlock = useLockPeriod(sheetId, period.name, false);
  const unlockOnce = useSubmitOnce(unlock);
  // the next action on the row clears the error the last one left
  const resetAll = () => {
    close.reset();
    softClose.reset();
    reopen.reset();
    lock.reset();
    unlock.reset();
  };
  return (
    <tr data-testid={`period-row-${period.name}`}>
      <td data-testid="period-name">{period.name}</td>
      <td data-testid="period-from">{period.from}</td>
      <td data-testid="period-to">{period.to}</td>
      <td data-testid="period-due-total"><Fig v={money(dueTotal)} /></td>
      <td data-testid="period-closed">{period.closed ? 'yes' : period.soft ? 'soft' : 'no'}</td>
      <td data-testid="period-fy">{period.fy}</td>
      <td data-testid="period-cap"><Fig v={period.cap} /></td>
      <td data-testid="period-locked">{period.locked ? 'yes' : 'no'}</td>
      <td data-testid="period-claims-count">{period.claimsCount}</td>
      <td>
        <button
          type="button"
          data-testid="period-close"
          disabled={close.isPending}
          onClick={() => {
            resetAll();
            closeOnce(undefined);
          }}
        >
          Close
        </button>{' '}
        <button
          type="button"
          data-testid="period-soft-close"
          disabled={softClose.isPending}
          onClick={() => {
            resetAll();
            softCloseOnce(undefined);
          }}
        >
          Soft-close
        </button>{' '}
        <button
          type="button"
          data-testid="period-reopen"
          disabled={reopen.isPending}
          onClick={() => {
            resetAll();
            reopenOnce(undefined);
          }}
        >
          Reopen
        </button>{' '}
        <button
          type="button"
          data-testid="period-lock"
          disabled={lock.isPending}
          onClick={() => {
            resetAll();
            lockOnce(undefined);
          }}
        >
          Lock
        </button>{' '}
        <button
          type="button"
          data-testid="period-unlock"
          disabled={unlock.isPending}
          onClick={() => {
            resetAll();
            unlockOnce(undefined);
          }}
        >
          Unlock
        </button>
        {close.isError && (
          <p role="alert" data-testid="period-error">
            Your role may not close a period, or this period is already closed.
          </p>
        )}
        {softClose.isError && (
          <p role="alert" data-testid="period-error">
            Your role may not close a period, or this period is already closed or soft-closed.
          </p>
        )}
        {reopen.isError && (
          <p role="alert" data-testid="period-error">
            Your role may not reopen a period, or this period is not closed or is locked.
          </p>
        )}
        {lock.isError && (
          <p role="alert" data-testid="period-error">
            Only a steward may lock a period, and this period may already be locked.
          </p>
        )}
        {unlock.isError && (
          <p role="alert" data-testid="period-error">
            Only a steward may unlock a period, and this period may not be locked.
          </p>
        )}
      </td>
    </tr>
  );
}

/** Generates one period per calendar month between two dates, the twelve of a fiscal year, or a year's four quarters, and shows how many were made. The
 *  count is cleared as soon as the button is pressed again. */
function GeneratePeriods({ sheetId }: { sheetId: string }) {
  const generate = useGeneratePeriods(sheetId);
  const generateOnce = useSubmitOnce(generate);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [year, setYear] = useState('');
  const [quartersYear, setQuartersYear] = useState('');
  const input = (testid: string, label: string, value: string, set: (v: string) => void, placeholder: string) => (
    <label>
      {label}{' '}
      <input
        data-testid={testid}
        placeholder={placeholder}
        value={value}
        onChange={(e) => {
          set(e.target.value);
          generate.reset();
        }}
      />
    </label>
  );
  return (
    <form
      data-testid="period-generate-form"
      onSubmit={(e) => {
        e.preventDefault();
        generateOnce({ from, to });
      }}
    >
      {input('period-generate-from', 'Months from', from, setFrom, 'yyyy-mm-dd (blank: today)')}{' '}
      {input('period-generate-to', 'to', to, setTo, 'yyyy-mm-dd')}{' '}
      <button type="submit" data-testid="period-generate" disabled={generate.isPending}>
        Generate monthly periods
      </button>{' '}
      {input('period-generate-fy-year', 'Fiscal year FY', year, setYear, 'yyyy')}{' '}
      <button
        type="button"
        data-testid="period-generate-fy"
        disabled={generate.isPending}
        onClick={() => generateOnce({ year })}
      >
        Generate fiscal year
      </button>{' '}
      {input('period-generate-quarters-year', 'Quarters of year', quartersYear, setQuartersYear, 'yyyy')}{' '}
      <button
        type="button"
        data-testid="period-generate-quarters"
        disabled={generate.isPending}
        onClick={() => generateOnce({ quarters: quartersYear })}
      >
        Generate quarters
      </button>
      {generate.isSuccess && (
        <>
          {' '}
          Made <strong data-testid="period-generated">{generate.data.made}</strong>
        </>
      )}
      {generate.isError && (
        <p role="alert" data-testid="period-generate-error">
          Enter a from and to date (yyyy-mm-dd, to on or after from), or a year (yyyy).
        </p>
      )}
    </form>
  );
}

/** Rolls a fiscal year over (a steward only) and shows how many periods it made, and undoes the last
 *  rollover. The count is cleared as soon as the button is pressed again; either press clears the
 *  other's error. */
function Rollover({ sheetId }: { sheetId: string }) {
  const rollover = useRollover(sheetId);
  const rolloverOnce = useSubmitOnce(rollover);
  const undo = useUndoRollover(sheetId);
  const undoOnce = useSubmitOnce(undo);
  const [year, setYear] = useState('');
  return (
    <form
      data-testid="rollover-form"
      onSubmit={(e) => {
        e.preventDefault();
        undo.reset();
        rolloverOnce(year);
      }}
    >
      <label>
        Roll over fiscal year FY{' '}
        <input
          data-testid="rollover-year"
          placeholder="yyyy"
          value={year}
          onChange={(e) => {
            setYear(e.target.value);
            rollover.reset();
            undo.reset();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="rollover" disabled={rollover.isPending}>
        Roll year over
      </button>{' '}
      <button
        type="button"
        data-testid="rollover-undo"
        disabled={undo.isPending}
        onClick={() => {
          rollover.reset();
          undoOnce();
        }}
      >
        Undo last rollover
      </button>
      {rollover.isSuccess && (
        <>
          {' '}
          Made <strong data-testid="rollover-made">{rollover.data.made}</strong>
        </>
      )}
      {rollover.isError && (
        <p role="alert" data-testid="rollover-error">
          Only a steward may roll a year over, and only a year (yyyy) that has periods.
        </p>
      )}
      {undo.isError && (
        <p role="alert" data-testid="rollover-error">
          Only the steward who made the last rollover may undo it, on the same day, while no claim
          belongs to a period it made.
        </p>
      )}
    </form>
  );
}

/** The sheet's periods with their due-totals, and the form that adds one. */
function Periods({ sheetId }: { sheetId: string }) {
  const periods = usePeriods(sheetId).data ?? [];
  const dueTotal = usePeriodDueTotal(sheetId);
  const add = useAddPeriod(sheetId);
  const submitOnce = useSubmitOnce(add);
  const [name, setName] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [cap, setCap] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitOnce(
      { name, from, to, cap },
      {
        onSuccess: () => {
          setName('');
          setFrom('');
          setTo('');
          setCap('');
        },
      },
    );
  };

  const field = (testid: string, label: string, value: string, set: (v: string) => void, placeholder?: string) => (
    <label>
      {label}{' '}
      <input
        data-testid={testid}
        placeholder={placeholder}
        value={value}
        onChange={(e) => {
          set(e.target.value);
          add.reset();
        }}
      />
    </label>
  );

  return (
    <section data-testid="periods">
      <h2>Periods</h2>
      <form data-testid="period-form" onSubmit={submit}>
        {field('period-form-name', 'Name', name, setName)}{' '}
        {field('period-form-from', 'From', from, setFrom, 'yyyy-mm-dd (blank: today)')}{' '}
        {field('period-form-to', 'To', to, setTo, 'yyyy-mm-dd')}{' '}
        {field('period-form-cap', 'Open claims per person', cap, setCap, 'whole number (blank: no cap)')}{' '}
        <button type="submit" data-testid="period-form-submit" disabled={add.isPending}>
          Add period
        </button>
        {add.isError && (
          <p role="alert" data-testid="period-form-error">
            Enter a name not used by another period, and a from and to date (yyyy-mm-dd, from on or before to) that
            overlap no other period, and a cap on open claims per person that is a whole number of at least 1, or blank.
          </p>
        )}
      </form>
      <GeneratePeriods sheetId={sheetId} />
      <Rollover sheetId={sheetId} />
      <table data-testid="period-list">
        <thead>
          <tr>
            <th>Period</th>
            <th>From</th>
            <th>To</th>
            <th>Due</th>
            <th>Closed</th>
            <th>Fiscal year</th>
            <th>Cap</th>
            <th>Locked</th>
            <th>Claims</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          {periods.map((p) => (
            <PeriodRow key={p.id} sheetId={sheetId} period={p} dueTotal={dueTotal(p)} />
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contributions = [
  SheetView.fill({ order: 6, Component: Periods }),
  PersonHead.fill({ order: 17, Component: PersonPeriodsHead }),
  PersonRow.fill({ order: 17, Component: PersonPeriods }),
];
