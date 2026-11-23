import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { ClaimRow } from '../../slots/defs/claimRow';
import { SheetMain } from '../../slots/defs/sheetMain';
import { countsFor, useClaims } from '../claims/claims';
import type { Claim } from '../claims/claims';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { countingFigure, showHundredths, useFloor, useRateOn } from '../rates/rates';
import type { RateOn } from '../rates/rates';
import { useLate, withLate } from '../terms/terms';
import type { Late } from '../terms/terms';
import { periodOf, periodsKey, usePeriods } from './periods';
import type { Period } from './periods';

type Fields = { name: string; from: string; to: string };
const EMPTY: Fields = { name: '', from: '', to: '' };

/** An open period's due-total (a closed one shows the total fixed at closing): the figures (with late charges) of the claims that count whose date falls in it. */
export function periodDue(period: Period, claims: Claim[], people: Person[], rate: RateOn, floor: bigint, late: Late): bigint {
  let total = 0n;
  for (const c of claims) {
    if (c.date < period.from || c.date > period.to) continue;
    const person = people.find((p) => p.id === c.personId);
    if (!person || !countsFor(c, person)) continue;
    total += withLate(c, countingFigure(c, person, rate, floor, late.roundsBy), late) ?? 0n;
  }
  return total;
}

/** A period's closed flag and the buttons that close and reopen it; a refused action shows an error. */
function PeriodClose({ sheetId, user, period }: { sheetId: string; user: string; period: Period }) {
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const close = useMutation({
    mutationFn: () =>
      postJson<Period>(
        `/api/sheets/${encodeURIComponent(sheetId)}/periods/${encodeURIComponent(period.name)}/close`,
        { user },
      ),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
    onError: () => setError('That period could not be closed.'),
  });
  const reopen = useMutation({
    mutationFn: () =>
      postJson<Period>(
        `/api/sheets/${encodeURIComponent(sheetId)}/periods/${encodeURIComponent(period.name)}/reopen`,
        { user },
      ),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Only a steward may reopen a period.'
          : 'That period could not be reopened.',
      ),
  });
  return (
    <>
      <td data-testid="period-closed">{period.closed ? 'yes' : 'no'}</td>
      <td>
        <button
          type="button"
          data-testid="period-close"
          disabled={close.isPending || period.closed}
          onClick={() => {
            setError('');
            once(() => close.mutateAsync());
          }}
        >
          Close
        </button>{' '}
        <button
          type="button"
          data-testid="period-reopen"
          disabled={reopen.isPending}
          onClick={() => {
            setError('');
            once(() => reopen.mutateAsync());
          }}
        >
          Reopen
        </button>
        {error && (
          <span role="alert" data-testid="period-error">
            {error}
          </span>
        )}
      </td>
    </>
  );
}

/** The sheet's periods with each one's due-total, and the form that adds one. */
function Periods({ sheetId, user }: { sheetId: string; user: string }) {
  const periods = usePeriods(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const people = usePeople(sheetId).data ?? [];
  const rate = useRateOn(sheetId);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  const [fields, setFields] = useState<Fields>(EMPTY);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();

  const save = useMutation({
    mutationFn: (f: Fields) =>
      postJson<Period>(`/api/sheets/${encodeURIComponent(sheetId)}/periods`, {
        user,
        name: f.name.trim(),
        from: f.from === '' ? null : f.from,
        to: f.to,
      }),
    onSuccess: async () => {
      setFields(EMPTY);
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 409
          ? 'That period name is in use, or its dates overlap another period.'
          : 'That period could not be added.',
      ),
  });

  const change = (f: Partial<Fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    setError('');
  };

  const once = useSubmitOnce();
  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    if (!/^\S+$/.test(fields.name.trim())) {
      setError('Enter a name with no spaces.');
      return;
    }
    if (fields.to === '') {
      setError('Enter a to-date.');
      return;
    }
    if (fields.from !== '' && fields.to < fields.from) {
      setError('The to-date must be on or after the from-date.');
      return;
    }
    once(() => save.mutateAsync(fields));
  };

  return (
    <section data-testid="periods-panel">
      <h2>Periods</h2>
      <form data-testid="period-form" onSubmit={submit}>
        <label>
          Name{' '}
          <input data-testid="period-form-name" value={fields.name} onChange={(e) => change({ name: e.target.value })} />
        </label>{' '}
        <label>
          From{' '}
          <input type="date" data-testid="period-form-from" value={fields.from} onChange={(e) => change({ from: e.target.value })} />
        </label>{' '}
        <label>
          To{' '}
          <input type="date" data-testid="period-form-to" value={fields.to} onChange={(e) => change({ to: e.target.value })} />
        </label>{' '}
        <button type="submit" data-testid="period-form-submit" disabled={save.isPending}>
          Add period
        </button>
        {error && (
          <p role="alert" data-testid="period-form-error">
            {error}
          </p>
        )}
      </form>
      <table data-testid="period-list">
        <thead>
          <tr>
            <th>Name</th>
            <th>From</th>
            <th>To</th>
            <th>Due total</th>
            <th>Closed</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          {periods.map((p) => (
            <tr key={p.id} data-testid={`period-row-${p.name}`}>
              <td data-testid="period-name">{p.name}</td>
              <td data-testid="period-from">{p.from}</td>
              <td data-testid="period-to">{p.to}</td>
              <td data-testid="period-due-total">
                {p.closedTotal ?? showHundredths(periodDue(p, claims, people, rate, floor, late))}
              </td>
              <PeriodClose sheetId={sheetId} user={user} period={p} />
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

/** The period a claim's date falls in; blank when none. */
function ClaimPeriod({ sheetId, claim }: { sheetId: string; user: string; person: Person; claim: Claim }) {
  const periods = usePeriods(sheetId).data ?? [];
  return (
    <span>
      period <span data-testid="claim-period">{periodOf(periods, claim.date)?.name ?? ''}</span>
    </span>
  );
}

export const contributions = [
  SheetMain.fill({ order: 6, Component: Periods }),
  ClaimRow.fill({ order: 15, Component: ClaimPeriod }),
];
