import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError } from '../../api/http';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { AMOUNT } from '../claims/claimsQuery';
import type { Person } from '../people/peopleQuery';
import { useRowError } from '../people/rowError';
import { useCurrentUser, useSheetId } from '../session/session';
import { sheetKey, useSheet } from '../sheet/sheetQuery';
import { addPlan, changePlanAmount, generatePlans, pausePlan, plansKey, usePlans } from './plansQuery';
import type { Plan } from './plansQuery';

const DATE = /^\d{4}-\d{2}-\d{2}$/;
const WHOLE = /^\d+$/;

// One plan on the person's row: what it is, whether it is paused, buttons that pause and resume it
// (as of the sheet's today), an entry that changes its amount for the claims generated from then on,
// and the list of its amount changes, oldest first; a refused action shows the plan's own error.
function PlanRow({ plan: p, sheetId, user }: { plan: Plan; sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [error, setError] = useRowError(p.personId);

  const pause = useSingleMutation({
    mutationFn: (on: boolean) => pausePlan(sheetId, p.id, on, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: plansKey(sheetId) });
    },
    onError: (e, on) =>
      setError(
        e instanceof HttpError && e.status === 409
          ? on
            ? 'The plan is already paused.'
            : 'The plan is not paused.'
          : on
            ? 'The plan could not be paused.'
            : 'The plan could not be resumed.',
      ),
  });

  const act = (on: boolean) => {
    setError('');
    pause.mutate(on);
  };

  const [amount, setAmount] = useState('');
  const change = useSingleMutation({
    mutationFn: (a: string) => changePlanAmount(sheetId, p.id, a, user),
    onSuccess: async () => {
      // the plan's DRAFT claims take the new amount too: the claims and totals are re-read
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
      setAmount('');
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && (e.status === 400 || e.status === 422)
          ? 'An amount has up to two decimals (and is not negative).'
          : e instanceof HttpError && (e.status === 409 || e.status === 423)
            ? "One of the plan's DRAFT claims cannot take the new amount."
            : "The plan's amount could not be changed.",
      ),
  });

  const saveAmount = () => {
    setError('');
    const a = amount.trim();
    if (!AMOUNT.test(a)) {
      setError('An amount has up to two decimals (and is not negative).');
      return;
    }
    change.mutate(a);
  };

  return (
    <li data-testid={`plan-row-${p.id}`}>
      <span data-testid="plan-amount-shown">{p.amount}</span> from{' '}
      <span data-testid="plan-start">{p.start}</span>{' '}
      {p.day !== null ? (
        <>
          monthly on day <span data-testid="plan-day">{p.day}</span>
        </>
      ) : (
        <>
          every <span data-testid="plan-every">{p.every}</span> days
        </>
      )}{' '}
      to <span data-testid="plan-end">{p.end}</span>
      {p.sheet && (
        <>
          {' '}
          on sheet <span data-testid="plan-sheet">{p.sheet}</span>
        </>
      )}
      ; made{' '}
      <span data-testid="plan-generated">{p.generated}</span>; next{' '}
      <span data-testid="plan-next-dates">{p.nextDates}</span>; paused{' '}
      <span data-testid="plan-paused">{p.paused ? 'yes' : 'no'}</span>{' '}
      <button type="button" data-testid="plan-pause" disabled={pause.isPending} onClick={() => act(true)}>
        Pause
      </button>{' '}
      <button type="button" data-testid="plan-resume" disabled={pause.isPending} onClick={() => act(false)}>
        Resume
      </button>{' '}
      <input
        data-testid="plan-amount"
        aria-label="New plan amount"
        placeholder="New amount"
        inputMode="decimal"
        value={amount}
        onChange={(e) => {
          setAmount(e.target.value);
          setError('');
        }}
      />{' '}
      <button type="button" data-testid="plan-amount-save" disabled={change.isPending} onClick={saveAmount}>
        Save amount
      </button>
      {(p.changes ?? []).length > 0 && (
        <ul>
          {(p.changes ?? []).map((c, i) => (
            <li key={i} data-testid="plan-change-line">
              {c.date} amount={c.amount}
            </li>
          ))}
        </ul>
      )}
      {error && (
        <span data-testid="plan-error" role="alert">
          {' '}
          {error}
        </span>
      )}
    </li>
  );
}

// The "Plans" column of the people table: the person's plans (each with how many claims it has
// made so far), and a form that adds one: an amount, a start date (blank: the sheet's today),
// every N days or monthly on a day of the month (1 to 31), and an end date.
function PlanCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const plans = usePlans(sheetId, user);
  const [amount, setAmount] = useState('');
  const [start, setStart] = useState('');
  const [every, setEvery] = useState('');
  const [day, setDay] = useState('');
  const [end, setEnd] = useState('');
  const [target, setTarget] = useState('');
  const [error, setError] = useRowError(person.id);

  const add = useSingleMutation({
    mutationFn: (input: { amount: string; start: string | null; every: number | null; day: number | null; end: string; sheet: string | null }) =>
      addPlan(sheetId, person.id, input, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: plansKey(sheetId) });
      setAmount('');
      setStart('');
      setEvery('');
      setDay('');
      setEnd('');
      setTarget('');
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && (e.status === 400 || e.status === 422)
          ? 'A plan needs an amount of up to two decimals, every N days (at least 1) or a day of the month (1 to 31), an end not before its start, and a sheet (if any) that is one of this sheet\'s descendants.'
          : 'The plan could not be added.',
      ),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const a = amount.trim();
    const s = start.trim();
    const n = every.trim();
    const d = day.trim();
    const t = end.trim();
    const g = target.trim();
    if (!AMOUNT.test(a)) {
      setError('An amount has up to two decimals (and is not negative).');
      return;
    }
    if ((s !== '' && !DATE.test(s)) || !DATE.test(t)) {
      setError('A plan date is yyyy-mm-dd.');
      return;
    }
    if ((n === '') === (d === '')) {
      setError('A plan repeats either every N days or monthly on a day of the month.');
      return;
    }
    if (n !== '' && (!WHOLE.test(n) || Number(n) < 1)) {
      setError('A plan repeats every whole number of days, at least 1.');
      return;
    }
    if (d !== '' && (!WHOLE.test(d) || Number(d) < 1 || Number(d) > 31)) {
      setError("A monthly plan's day of the month is from 1 to 31.");
      return;
    }
    if (s !== '' && t < s) {
      setError('A plan cannot end before it starts.');
      return;
    }
    add.mutate({
      amount: a,
      start: s === '' ? null : s,
      every: n === '' ? null : Number(n),
      day: d === '' ? null : Number(d),
      end: t,
      sheet: g === '' ? null : g,
    });
  };

  const edited = (set: (v: string) => void) => (v: string) => {
    set(v);
    setError('');
  };

  return (
    <td>
      <ul>
        {(plans.data ?? [])
          .filter((p) => p.personId === person.id)
          .map((p) => (
            <PlanRow key={p.id} plan={p} sheetId={sheetId} user={user} />
          ))}
      </ul>
      <form onSubmit={submit}>
        <input
          data-testid="plan-form-amount"
          aria-label="Plan amount"
          placeholder="Amount"
          inputMode="decimal"
          value={amount}
          onChange={(e) => edited(setAmount)(e.target.value)}
        />{' '}
        <input
          data-testid="plan-form-start"
          aria-label="Plan start"
          placeholder="start yyyy-mm-dd"
          value={start}
          onChange={(e) => edited(setStart)(e.target.value)}
        />{' '}
        <input
          data-testid="plan-form-every"
          aria-label="Plan every N days"
          placeholder="every N days"
          inputMode="numeric"
          value={every}
          onChange={(e) => edited(setEvery)(e.target.value)}
        />{' '}
        <input
          data-testid="plan-form-day"
          aria-label="Plan day of the month"
          placeholder="or monthly on day (1-31)"
          inputMode="numeric"
          value={day}
          onChange={(e) => edited(setDay)(e.target.value)}
        />{' '}
        <input
          data-testid="plan-form-sheet"
          aria-label="Plan sheet"
          placeholder="on descendant sheet (optional)"
          value={target}
          onChange={(e) => edited(setTarget)(e.target.value)}
        />{' '}
        <input
          data-testid="plan-form-end"
          aria-label="Plan end"
          placeholder="end yyyy-mm-dd"
          value={end}
          onChange={(e) => edited(setEnd)(e.target.value)}
        />{' '}
        <button type="submit" data-testid="plan-form-submit" disabled={add.isPending}>
          Add plan
        </button>
        {error && (
          <span data-testid="plan-error" role="alert">
            {error}
          </span>
        )}
      </form>
    </td>
  );
}

// The generate button: makes, for every plan on the sheet, the DRAFT claims due by the sheet's
// today that it has not made yet. Shows how many were made; the count is cleared while it runs.
function GeneratePlans() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const queryClient = useQueryClient();
  const [made, setMade] = useState<number | null>(null);
  const [error, setError] = useState('');
  useEffect(() => {
    setMade(null);
    setError('');
  }, [sheetId]);

  const run = useSingleMutation({
    mutationFn: () => generatePlans(sheetId, user),
    onSuccess: async (r) => {
      setMade(r.made);
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
    },
    onError: () => setError("The plans' claims could not be generated."),
  });

  if (!user || !sheet.data) return null;

  return (
    <section data-testid="plans-panel">
      <button
        type="button"
        data-testid="plan-generate"
        disabled={run.isPending}
        onClick={() => {
          setMade(null);
          setError('');
          run.mutate();
        }}
      >
        Generate plan claims
      </button>{' '}
      {made !== null && (
        <>
          Made <span data-testid="plan-generated-count">{made}</span>
        </>
      )}
      {error && (
        <span data-testid="plan-generate-error" role="alert">
          {error}
        </span>
      )}
    </section>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 47, Component: () => <th>Plans</th> }),
  PersonColumnCells.fill({ order: 47, Component: PlanCell }),
  HomeMain.fill({ order: 14.5, Component: GeneratePlans }),
];
