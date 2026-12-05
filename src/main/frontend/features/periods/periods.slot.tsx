import { useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError } from '../../api/http';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useClaims } from '../claims/claimsQuery';
import { usePeople } from '../people/peopleQuery';
import { useRates } from '../rates/ratesQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { fiscalYearOf, useFiscalStartMonth, useFloor, useLate } from '../settings/settingsQuery';
import { addPeriod, closePeriod, lockPeriod, softClosePeriod, generateFiscalYear, generatePeriods, generateQuarters, reopenPeriod, periodsKey, usePeriods } from './periodsQuery';
import type { PeriodInput } from './periodsQuery';
import type { Period } from './periodsQuery';
import { periodClaimsCount, periodDueTotal } from './periodDueTotal';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

// The sheet's periods: a form that adds one, and each period with its due-total.
function Periods() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const periods = usePeriods(sheetId, user, sheet.isSuccess);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const claims = useClaims(sheetId, user, sheet.isSuccess);
  const rates = useRates(sheetId, user, sheet.isSuccess);
  const floor = useFloor(sheetId, user, sheet.isSuccess);
  const late = useLate(sheetId, user, sheet.isSuccess);
  const fiscalStart = useFiscalStartMonth(sheetId, user, sheet.isSuccess);

  if (!user || !sheet.data) return null;
  const ready = people.data && claims.data && rates.data && floor && late;

  return (
    <section data-testid="periods">
      <h2>Periods</h2>
      <PeriodForm sheetId={sheetId} user={user} />
      <GenerateForm sheetId={sheetId} user={user} />
      {periods.isError && <p role="alert">The periods could not be loaded.</p>}
      <table>
        <thead>
          <tr>
            <th>Period</th>
            <th>From</th>
            <th>To</th>
            <th>Fiscal year</th>
            <th>Due total</th>
            <th>Closed</th>
            <th>Cap</th>
            <th>Locked</th>
            <th>Claims</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          {(periods.data ?? []).map((p) => (
            <tr key={p.id} data-testid={`period-row-${p.name}`}>
              <td data-testid="period-name">{p.name}</td>
              <td data-testid="period-from">{p.from}</td>
              <td data-testid="period-to">{p.to}</td>
              <td data-testid="period-fy">{fiscalStart !== undefined ? fiscalYearOf(p.from, fiscalStart) : ''}</td>
              <td data-testid="period-due-total">
                {ready || p.closed ? periodDueTotal(p, people.data ?? [], claims.data ?? [], rates.data ?? [], floor ?? '0.00', late ?? { today: '', terms: 0, latePct: '0.00' }) : ''}
              </td>
              <td data-testid="period-closed">{p.closed ? (p.soft ? 'soft' : 'yes') : 'no'}</td>
              <td data-testid="period-cap">{p.cap ?? ''}</td>
              <td data-testid="period-locked">{p.locked ? 'yes' : 'no'}</td>
              <td data-testid="period-claims-count">{claims.data ? periodClaimsCount(p, claims.data) : ''}</td>
              <td>
                <PeriodActions sheetId={sheetId} user={user} period={p} />
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

function PeriodActions({ sheetId, user, period }: { sheetId: string; user: string; period: Period }) {
  const queryClient = useQueryClient();
  const [error, setError] = useState('');

  const close = useSingleMutation({
    mutationFn: () => closePeriod(sheetId, period.id, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'The period could not be closed: your role may not close a period.'
          : 'The period could not be closed: it is already closed.',
      ),
  });

  const softClose = useSingleMutation({
    mutationFn: () => softClosePeriod(sheetId, period.id, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'The period could not be soft-closed: your role may not close a period.'
          : 'The period could not be soft-closed: it is already closed.',
      ),
  });

  const reopen = useSingleMutation({
    mutationFn: () => reopenPeriod(sheetId, period.id, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'The period could not be reopened: your role may not reopen a period.'
          : e instanceof HttpError && e.status === 409 && period.locked
            ? 'The period could not be reopened: it is locked.'
            : 'The period could not be reopened: it is not closed.',
      ),
  });

  const lock = useSingleMutation({
    mutationFn: (v: boolean) => lockPeriod(sheetId, period.id, v, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
    onError: (e, v) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? `The period could not be ${v ? 'locked' : 'unlocked'}: only a steward may ${v ? 'lock' : 'unlock'} a period.`
          : v
            ? 'The period could not be locked: it is already locked.'
            : 'The period could not be unlocked: it is not locked.',
      ),
  });

  return (
    <>
      {(!period.closed || period.soft) && (
        <button
          type="button"
          data-testid="period-close"
          disabled={close.isPending}
          onClick={() => {
            setError('');
            close.mutate();
          }}
        >
          Close
        </button>
      )}
      <button
        type="button"
        data-testid="period-soft-close"
        disabled={softClose.isPending}
        onClick={() => {
          setError('');
          softClose.mutate();
        }}
      >
        Soft-close
      </button>
      <button
        type="button"
        data-testid="period-reopen"
        disabled={reopen.isPending}
        onClick={() => {
          setError('');
          reopen.mutate();
        }}
      >
        Reopen
      </button>
      <button
        type="button"
        data-testid="period-lock"
        disabled={lock.isPending}
        onClick={() => {
          setError('');
          lock.mutate(true);
        }}
      >
        Lock
      </button>
      <button
        type="button"
        data-testid="period-unlock"
        disabled={lock.isPending}
        onClick={() => {
          setError('');
          lock.mutate(false);
        }}
      >
        Unlock
      </button>
      {error && (
        <span data-testid="period-error" role="alert">
          {error}
        </span>
      )}
    </>
  );
}

function PeriodForm({ sheetId, user }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [name, setName] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [cap, setCap] = useState('');
  const [error, setError] = useState('');

  const save = useSingleMutation({
    mutationFn: (v: PeriodInput) => addPeriod(sheetId, v, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
      setName('');
      setFrom('');
      setTo('');
      setCap('');
    },
    onError: () => setError('The period could not be added: its name is in use, or its dates overlap another period.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const n = name.trim();
    const f = from.trim();
    const t = to.trim();
    if (n === '') {
      setError('A period needs a name.');
      return;
    }
    if (!DATE.test(f) || !DATE.test(t)) {
      setError('A period needs a from and a to date (yyyy-mm-dd).');
      return;
    }
    if (t < f) {
      setError('A period’s to-date is on or after its from-date.');
      return;
    }
    const c = cap.trim();
    if (c !== '' && !/^[0-9]+$/.test(c)) {
      setError('A period’s cap is a whole number, or blank for none.');
      return;
    }
    if (c !== '' && Number(c) < 1) {
      setError('A period’s cap is at least 1, or blank for none.');
      return;
    }
    save.mutate({ name: n, from: f, to: t, cap: c === '' ? null : Number(c) });
  };

  const field = (set: (v: string) => void) => (e: { target: { value: string } }) => {
    set(e.target.value);
    setError('');
  };

  return (
    <form onSubmit={submit} data-testid="period-form">
      <label>
        Name <input data-testid="period-form-name" value={name} onChange={field(setName)} />
      </label>{' '}
      <label>
        From <input data-testid="period-form-from" type="date" value={from} onChange={field(setFrom)} />
      </label>{' '}
      <label>
        To <input data-testid="period-form-to" type="date" value={to} onChange={field(setTo)} />
      </label>{' '}
      <label>
        Cap <input data-testid="period-form-cap" inputMode="numeric" value={cap} onChange={field(setCap)} />
      </label>{' '}
      <button type="submit" data-testid="period-form-submit" disabled={save.isPending}>
        Add period
      </button>
      {error && (
        <span data-testid="period-form-error" role="alert">
          {error}
        </span>
      )}
    </form>
  );
}

// Generates one period per calendar month between two dates, the twelve monthly periods of a
// fiscal year (by the same rule), or a calendar year's four quarters, and shows how many were made.
function GenerateForm({ sheetId, user }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [year, setYear] = useState('');
  const [quarterYear, setQuarterYear] = useState('');
  const [error, setError] = useState('');
  const [made, setMade] = useState<number | null>(null);

  const generate = useSingleMutation({
    mutationFn: (v: { from: string | null; to: string | null }) => generatePeriods(sheetId, v, user),
    onSuccess: async (r) => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
      setMade(r.made);
    },
    onError: () => setError('The periods could not be generated: the to-date is before the from-date.'),
  });

  const generateFy = useSingleMutation({
    mutationFn: (y: number | null) => generateFiscalYear(sheetId, y, user),
    onSuccess: async (r) => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
      setMade(r.made);
    },
    onError: () => setError('The fiscal year’s periods could not be generated: the year is not a year.'),
  });

  const generateQ = useSingleMutation({
    mutationFn: (y: number | null) => generateQuarters(sheetId, y, user),
    onSuccess: async (r) => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
      setMade(r.made);
    },
    onError: () => setError('The quarters could not be generated: the year is not a year.'),
  });

  const submitQuarters = () => {
    setError('');
    setMade(null);
    const y = quarterYear.trim();
    if (y !== '' && (!/^\d{1,4}$/.test(y) || Number(y) < 1)) {
      setError('A year is yyyy.');
      return;
    }
    generateQ.mutate(y === '' ? null : Number(y));
  };

  const submitFy = () => {
    setError('');
    setMade(null);
    const y = year.trim();
    if (y !== '' && !/^\d{1,4}$/.test(y)) {
      setError('A fiscal year is a year (yyyy).');
      return;
    }
    if (y !== '' && (Number(y) < 1 || Number(y) > 9998)) {
      setError('A fiscal year is a year (yyyy).');
      return;
    }
    generateFy.mutate(y === '' ? null : Number(y));
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    setMade(null);
    const f = from.trim();
    const t = to.trim();
    if ((f !== '' && !DATE.test(f)) || (t !== '' && !DATE.test(t))) {
      setError('Dates are yyyy-mm-dd.');
      return;
    }
    if (f !== '' && t !== '' && t < f) {
      setError('The periods could not be generated: the to-date is before the from-date.');
      return;
    }
    generate.mutate({ from: f === '' ? null : f, to: t === '' ? null : t });
  };

  const field = (set: (v: string) => void) => (e: { target: { value: string } }) => {
    set(e.target.value);
    setError('');
  };

  return (
    <form onSubmit={submit} data-testid="period-generate-form">
      <label>
        From <input data-testid="period-generate-from" type="date" value={from} onChange={field(setFrom)} />
      </label>{' '}
      <label>
        To <input data-testid="period-generate-to" type="date" value={to} onChange={field(setTo)} />
      </label>{' '}
      <button type="submit" data-testid="period-generate" disabled={generate.isPending}>
        Generate monthly periods
      </button>{' '}
      <label>
        Fiscal year FY{' '}
        <input data-testid="period-generate-fy-year" inputMode="numeric" placeholder="yyyy" value={year} onChange={field(setYear)} />
      </label>{' '}
      <button type="button" data-testid="period-generate-fy" disabled={generateFy.isPending} onClick={submitFy}>
        Generate fiscal year
      </button>{' '}
      <label>
        Quarters of{' '}
        <input data-testid="period-generate-quarters-year" inputMode="numeric" placeholder="yyyy" value={quarterYear} onChange={field(setQuarterYear)} />
      </label>{' '}
      <button type="button" data-testid="period-generate-quarters" disabled={generateQ.isPending} onClick={submitQuarters}>
        Generate quarters
      </button>
      {made !== null && (
        <span>
          {' '}Made: <span data-testid="period-generated">{made}</span>
        </span>
      )}
      {error && (
        <span data-testid="period-generate-error" role="alert">
          {error}
        </span>
      )}
    </form>
  );
}

export const contribution = HomeMain.fill({ order: 6, Component: Periods });
