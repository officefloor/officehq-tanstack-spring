import { useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { countsLive, formatCents, heldIds, toCents, useClaims } from '../claims/claimsQuery';
import type { Claim } from '../claims/claimsQuery';
import { gradeOn, usePeople } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { claimDue, NA, rateFor, useRates } from '../rates/ratesQuery';
import type { Rate } from '../rates/ratesQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { useFloor, useLate } from '../settings/settingsQuery';
import type { Late } from '../claims/overdue';
import { addPeriod, closePeriod, reopenPeriod, periodsKey, usePeriods } from './periodsQuery';
import type { Period } from './periodsQuery';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

/** A period's due-total: the due of the counting claims dated in it, as each claim shows it,
 *  skipping n/a and the OPEN claims of people on hold (a live figure raised to the sheet's floor, an overdue claim's late charge on top); 0.00 with nothing that counts. A closed period keeps the total fixed when closed. */
function periodDueTotal(period: Period, people: Person[], claims: Claim[], rates: Rate[], floor: string, late: Late): string {
  if (period.closed && period.closedTotal !== null) return period.closedTotal;
  const byId = new Map(people.map((p) => [p.id, p]));
  const held = heldIds(people);
  let cents = 0;
  for (const c of claims) {
    if (!countsLive(c, held) || c.date < period.from || c.date > period.to) continue;
    const person = byId.get(c.personId);
    if (person === undefined) continue;
    const d = claimDue(c, rateFor(rates, gradeOn(person, c.date), c.date), floor, late);
    if (d !== NA) cents += toCents(d);
  }
  return formatCents(cents);
}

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

  if (!user || !sheet.data) return null;
  const ready = people.data && claims.data && rates.data && floor && late;

  return (
    <section data-testid="periods">
      <h2>Periods</h2>
      <PeriodForm sheetId={sheetId} user={user} />
      {periods.isError && <p role="alert">The periods could not be loaded.</p>}
      <table>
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
          {(periods.data ?? []).map((p) => (
            <tr key={p.id} data-testid={`period-row-${p.name}`}>
              <td data-testid="period-name">{p.name}</td>
              <td data-testid="period-from">{p.from}</td>
              <td data-testid="period-to">{p.to}</td>
              <td data-testid="period-due-total">
                {ready || p.closed ? periodDueTotal(p, people.data ?? [], claims.data ?? [], rates.data ?? [], floor ?? '0.00', late ?? { today: '', terms: 0, latePct: '0.00' }) : ''}
              </td>
              <td data-testid="period-closed">{p.closed ? 'yes' : 'no'}</td>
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
    onError: () => setError('The period could not be closed: it is already closed.'),
  });

  const reopen = useSingleMutation({
    mutationFn: () => reopenPeriod(sheetId, period.id, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
    onError: () => setError('The period could not be reopened: only a steward can reopen a closed period.'),
  });

  return (
    <>
      {!period.closed && (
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
        data-testid="period-reopen"
        disabled={reopen.isPending}
        onClick={() => {
          setError('');
          reopen.mutate();
        }}
      >
        Reopen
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
  const [error, setError] = useState('');

  const save = useSingleMutation({
    mutationFn: (v: { name: string; from: string; to: string }) => addPeriod(sheetId, v, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
      setName('');
      setFrom('');
      setTo('');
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
    save.mutate({ name: n, from: f, to: t });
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

export const contribution = HomeMain.fill({ order: 6, Component: Periods });
