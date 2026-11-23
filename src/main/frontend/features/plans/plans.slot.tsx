import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { claimsKey } from '../claims/claims';
import { peopleKey } from '../people/people';
import type { Person } from '../people/people';
import { useRowError } from '../people/rowError';
import { plansKey, usePlans } from './plans';
import type { Plan } from './plans';

function PlansHead() {
  return <th>Plans</th>;
}

type PlanForm = { amount: string; start: string; every: string; day: string; end: string; sheet: string };
const EMPTY: PlanForm = { amount: '', start: '', every: '', day: '', end: '', sheet: '' };

/** One plan of a person: its terms, how many claims it has made, its next dates, whether it is
 *  paused, and the buttons that pause and resume it (a refusal shows as the plan's own error). */
function PlanItem({ sheetId, user, person, plan: p }: { sheetId: string; user: string; person: Person; plan: Plan }) {
  const { error, setError, act } = useRowError(person.id);
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const pause = useMutation({
    mutationFn: (on: boolean) =>
      postJson<Plan>(`/api/sheets/${encodeURIComponent(sheetId)}/plans/${p.id}/${on ? 'pause' : 'resume'}`, { user }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: plansKey(sheetId) });
    },
    onError: (_e, on) => setError(on ? 'That plan could not be paused.' : 'That plan could not be resumed.'),
  });
  const [amount, setAmount] = useState(p.amount);
  const change = useMutation({
    mutationFn: (a: string) =>
      postJson<Plan>(`/api/sheets/${encodeURIComponent(sheetId)}/plans/${p.id}/amount`, { user, amount: a }),
    onSuccess: async (saved) => {
      setAmount(saved.amount);
      // The plan's DRAFT claims take the new amount, which can change the people's totals too.
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: plansKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
      ]);
    },
    onError: () =>
      setError('That amount could not be saved: it is above zero with at most two decimals, and the claim form must accept it on each of the plan\'s drafts.'),
  });
  const press = (on: boolean) => {
    act();
    once(() => pause.mutateAsync(on));
  };
  return (
    <li data-testid={`plan-row-${p.id}`}>
      <input
        data-testid="plan-amount"
        aria-label="Plan amount"
        value={amount}
        onChange={(e) => {
          setAmount(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="plan-amount-save"
        disabled={change.isPending}
        onClick={() => {
          act();
          if (amount.trim() === '') {
            setError('Enter an amount.');
            return;
          }
          once(() => change.mutateAsync(amount));
        }}
      >
        Save amount
      </button>{' '}
      from <span data-testid="plan-start">{p.start}</span>{' '}
      {p.day != null ? (
        <>
          monthly on day <span data-testid="plan-day">{p.day}</span>
        </>
      ) : (
        <>
          every <span data-testid="plan-every">{p.every}</span> days
        </>
      )}{' '}
      {p.sheet && (
        <>
          on sheet <span data-testid="plan-sheet">{p.sheet}</span>{' '}
        </>
      )}
      to <span data-testid="plan-end">{p.end}</span>;
      made <span data-testid="plan-generated">{p.generated}</span>;
      next <span data-testid="plan-next-dates">{(p.nextDates ?? []).join(', ')}</span>;
      paused <span data-testid="plan-paused">{p.paused ? 'yes' : 'no'}</span>{' '}
      <button type="button" data-testid="plan-pause" disabled={pause.isPending} onClick={() => press(true)}>
        Pause
      </button>{' '}
      <button type="button" data-testid="plan-resume" disabled={pause.isPending} onClick={() => press(false)}>
        Resume
      </button>
      {error && (
        <span role="alert" data-testid="plan-error">
          {error}
        </span>
      )}
      {(p.changes ?? []).length > 0 && (
        <ol>
          {p.changes.map((c, i) => (
            <li key={i} data-testid="plan-change-line">
              {c}
            </li>
          ))}
        </ol>
      )}
    </li>
  );
}

/** The person's plans (in the order they were added, each with how many claims it has made) and
 *  the form that adds one: an amount, a start date, every N days or (instead) a day of the month,
 *  and an end date. */
function PersonPlans({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const plans = usePlans(sheetId);
  const mine = (plans.data ?? []).filter((p) => p.personId === person.id);
  const [form, setForm] = useState<PlanForm>(EMPTY);
  const { error, setError, act } = useRowError(person.id);
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const add = useMutation({
    mutationFn: (f: PlanForm) =>
      postJson<Plan>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/plans`, {
        user,
        amount: f.amount,
        start: f.start || null,
        every: f.every,
        day: f.day,
        end: f.end || null,
        sheet: f.sheet.trim() || null,
      }),
    onSuccess: async () => {
      setForm(EMPTY);
      await queryClient.invalidateQueries({ queryKey: plansKey(sheetId) });
    },
    onError: () => setError('That plan could not be added: check the amount, the interval or day, the dates and the sheet (a descendant).'),
  });
  const field = (key: keyof PlanForm, label: string, type = 'text') => (
    <input
      data-testid={`plan-form-${key}`}
      aria-label={label}
      placeholder={label}
      type={type}
      value={form[key]}
      onChange={(e) => {
        setForm({ ...form, [key]: e.target.value });
        setError('');
      }}
    />
  );
  return (
    <td>
      <ul>
        {mine.map((p) => (
          <PlanItem key={p.id} sheetId={sheetId} user={user} person={person} plan={p} />
        ))}
      </ul>
      {field('amount', 'Plan amount')} {field('start', 'Plan start', 'date')} {field('every', 'Every N days')}{' '}
      {field('day', 'Or monthly on day')}{' '}
      {field('end', 'Plan end', 'date')} {field('sheet', 'For a descendant sheet (id)')}{' '}
      <button
        type="button"
        data-testid="plan-form-submit"
        disabled={add.isPending}
        onClick={() => {
          act();
          const every = form.every.trim() !== '';
          const day = form.day.trim() !== '';
          if (form.amount.trim() === '' || every === day || form.start === '' || form.end === '') {
            setError('Enter an amount, a start, every N days or a day of the month, and an end.');
            return;
          }
          once(() => add.mutateAsync(form));
        }}
      >
        Add plan
      </button>
      {error && (
        <span role="alert" data-testid="plan-error">
          {error}
        </span>
      )}
    </td>
  );
}

type Generated = { made: number };

/** The generate button: makes every plan's due DRAFT claims and shows how many were made. */
function GeneratePlans({ sheetId, user }: { sheetId: string; user: string }) {
  const [made, setMade] = useState<number | null>(null);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const generate = useMutation({
    mutationFn: () =>
      postJson<Generated>(`/api/sheets/${encodeURIComponent(sheetId)}/plans/generate`, { user }),
    onSuccess: async (r) => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: plansKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
      ]);
      setMade(r.made);
    },
    onError: () => setError('The plans could not be generated.'),
  });
  return (
    <section data-testid="plans-box">
      <h2>Plans</h2>
      <button
        type="button"
        data-testid="plan-generate"
        disabled={generate.isPending}
        onClick={() => {
          setError('');
          setMade(null);
          once(() => generate.mutateAsync());
        }}
      >
        Generate planned claims
      </button>
      {' '}Made <span data-testid="plan-generated-count">{made ?? ''}</span>
      {error && (
        <span role="alert" data-testid="plan-generate-error">
          {error}
        </span>
      )}
    </section>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 85, Component: PlansHead }),
  PersonRow.fill({ order: 85, Component: PersonPlans }),
  SheetMain.fill({ order: 17, Component: GeneratePlans }),
];
