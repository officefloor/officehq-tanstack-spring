import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { countsLive, heldIdsOf, useClaims } from '../claims/useClaims';
import { gradeOn, usePeople } from '../people/usePeople';
import { hundredths, money, useClaimDue } from '../rates/useRates';
import { useAddPeriod, useClosePeriod, usePeriods, useReopenPeriod, type Period } from './usePeriods';

/**
 * A period's due-total in hundredths: the figures (as each claim row shows them) of the claims that
 * count live (not the OPEN claims of people on hold) whose date falls in the period; n/a ones add
 * nothing.
 */
export function usePeriodDueTotal(sheetId: string): (period: Period) => bigint {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const dueOfClaim = useClaimDue(sheetId);
  const heldIds = heldIdsOf(people);
  return (period) =>
    period.closed && period.closedTotal !== null
      ? hundredths(period.closedTotal)
      : claims
      .filter((c) => countsLive(c, heldIds) && period.from <= c.date && c.date <= period.to)
      .reduce((sum, c) => {
        const person = people.find((p) => p.id === c.personId);
        return sum + (dueOfClaim(c, gradeOn(person, c.date)) ?? 0n);
      }, 0n);
}

/** One period's row: its dates, due-total (fixed once closed), closed yes/no and the close and reopen buttons. */
function PeriodRow({ sheetId, period, dueTotal }: { sheetId: string; period: Period; dueTotal: bigint }) {
  const close = useClosePeriod(sheetId, period.name);
  const closeOnce = useSubmitOnce(close);
  const reopen = useReopenPeriod(sheetId, period.name);
  const reopenOnce = useSubmitOnce(reopen);
  return (
    <tr data-testid={`period-row-${period.name}`}>
      <td data-testid="period-name">{period.name}</td>
      <td data-testid="period-from">{period.from}</td>
      <td data-testid="period-to">{period.to}</td>
      <td data-testid="period-due-total">{money(dueTotal)}</td>
      <td data-testid="period-closed">{period.closed ? 'yes' : 'no'}</td>
      <td>
        <button
          type="button"
          data-testid="period-close"
          disabled={close.isPending}
          onClick={() => {
            reopen.reset();
            closeOnce(undefined);
          }}
        >
          Close
        </button>{' '}
        <button
          type="button"
          data-testid="period-reopen"
          disabled={reopen.isPending}
          onClick={() => {
            close.reset();
            reopenOnce(undefined);
          }}
        >
          Reopen
        </button>
        {close.isError && (
          <p role="alert" data-testid="period-error">
            This period is already closed.
          </p>
        )}
        {reopen.isError && (
          <p role="alert" data-testid="period-error">
            Only a steward may reopen a period, and only one that is closed.
          </p>
        )}
      </td>
    </tr>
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

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitOnce(
      { name, from, to },
      {
        onSuccess: () => {
          setName('');
          setFrom('');
          setTo('');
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
        <button type="submit" data-testid="period-form-submit" disabled={add.isPending}>
          Add period
        </button>
        {add.isError && (
          <p role="alert" data-testid="period-form-error">
            Enter a name not used by another period, and a from and to date (yyyy-mm-dd, from on or before to) that
            overlap no other period.
          </p>
        )}
      </form>
      <table data-testid="period-list">
        <thead>
          <tr>
            <th>Period</th>
            <th>From</th>
            <th>To</th>
            <th>Due</th>
            <th>Closed</th>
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

export const contributions = [SheetView.fill({ order: 6, Component: Periods })];
