import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { useSubmitOnce } from '../../api/once';
import { useCurrentUser } from '../session/session';
import { liveClaims, usePeople } from '../people/people';
import { fromCents, hundredths, useRates } from '../rates/rates';
import { useFloorCents, useLateTerms } from '../settings/settings';
import { claimDueCents, counts, useClaims } from '../claims/claims';
import { addPeriod, closePeriod, reopenPeriod, periodsKey, usePeriods, type Period, type PeriodInput } from './periods';

const EMPTY: PeriodInput = { name: '', from: '', to: '' };

// The sheet's periods: one form adds a period (a name unique on the sheet, a from and to date,
// both inclusive, overlapping no other). The table shows each period with its due-total: the due
// of the counted (OPEN and SETTLED) claims dated in it, a claim with no figure skipped — or, once
// the period is closed, the total fixed when it was closed.
function Periods({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const periods = usePeriods(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const people = usePeople(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const floor = useFloorCents(sheetId);
  const lateTerms = useLateTerms(sheetId);
  const [form, setForm] = useState<PeriodInput>(EMPTY);

  const save = useMutation({
    mutationFn: (p: PeriodInput) => addPeriod(sheetId, p, user),
    onSuccess: async () => {
      setForm(EMPTY);
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
  const submitOnce = useSubmitOnce();

  const change = (patch: Partial<PeriodInput>) => {
    setForm((f) => ({ ...f, ...patch }));
    save.reset();
  };

  const gradesOf = new Map(people.map((p) => [p.id, p.grades]));
  const dueTotal = (from: string, to: string) =>
    liveClaims(claims, people)
      .filter((c) => counts(c) && from <= c.date && c.date <= to)
      .reduce((sum, c) => {
        const grades = gradesOf.get(c.personId);
        const due = grades === undefined ? undefined : claimDueCents(c, rates, grades, floor, lateTerms);
        return due === undefined ? sum : sum + due;
      }, 0n);

  return (
    <section data-testid="periods">
      <h2>Periods</h2>
      <form
        data-testid="period-form"
        onSubmit={(e) => {
          e.preventDefault();
          // The server refuses a blank name, a name already on the sheet, a from-date after the
          // to-date, or a period overlapping another; each shows the form's error.
          submitOnce(() => {
            save.reset();
            return save.mutateAsync(form);
          });
        }}
      >
        <label>
          Name{' '}
          <input data-testid="period-form-name" value={form.name} onChange={(e) => change({ name: e.target.value })} />
        </label>{' '}
        <label>
          From{' '}
          <input data-testid="period-form-from" type="date" value={form.from} onChange={(e) => change({ from: e.target.value })} />
        </label>{' '}
        <label>
          To{' '}
          <input data-testid="period-form-to" type="date" value={form.to} onChange={(e) => change({ to: e.target.value })} />
        </label>{' '}
        <button type="submit" data-testid="period-form-submit" disabled={save.isPending}>
          Add period
        </button>
        {save.isError && (
          <span data-testid="period-form-error" role="alert">
            A period needs a name not already on the sheet, a to-date on or after its from-date, and no overlap with another period.
          </span>
        )}
      </form>
      <table data-testid="period-list">
        <thead>
          <tr>
            <th>Period</th>
            <th>From</th>
            <th>To</th>
            <th>Due total</th>
            <th>Closed</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          {periods.map((p) => (
            <PeriodRow
              key={p.id}
              sheetId={sheetId}
              period={p}
              dueTotal={p.closed && p.closedTotal != null ? hundredths(p.closedTotal) : dueTotal(p.from, p.to)}
            />
          ))}
        </tbody>
      </table>
    </section>
  );
}

// One period: its values, whether it is closed, and the buttons that close and reopen it. The
// server refuses closing a period already closed, and reopening one not closed or by anyone but a
// steward; the row shows the error until the next action on it.
function PeriodRow({ sheetId, period: p, dueTotal }: { sheetId: string; period: Period; dueTotal: bigint }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const close = useMutation({
    mutationFn: () => closePeriod(sheetId, p.id, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
  const reopen = useMutation({
    mutationFn: () => reopenPeriod(sheetId, p.id, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
  const pending = close.isPending || reopen.isPending;

  return (
    <tr data-testid={`period-row-${p.name}`}>
      <td data-testid="period-name">{p.name}</td>
      <td data-testid="period-from">{p.from}</td>
      <td data-testid="period-to">{p.to}</td>
      <td data-testid="period-due-total">{fromCents(dueTotal)}</td>
      <td data-testid="period-closed">{p.closed ? 'yes' : 'no'}</td>
      <td>
        <button
          type="button"
          data-testid="period-close"
          disabled={pending}
          onClick={() => {
            close.reset();
            reopen.reset();
            close.mutate();
          }}
        >
          Close
        </button>{' '}
        <button
          type="button"
          data-testid="period-reopen"
          disabled={pending}
          onClick={() => {
            close.reset();
            reopen.reset();
            reopen.mutate();
          }}
        >
          Reopen
        </button>
        {close.isError && (
          <span data-testid="period-error" role="alert">
            The period is already closed.
          </span>
        )}
        {reopen.isError && (
          <span data-testid="period-error" role="alert">
            Only a steward may reopen a period, and only a closed one.
          </span>
        )}
      </td>
    </tr>
  );
}

export const contribution = HomeMain.fill({ order: 6, Component: Periods });
