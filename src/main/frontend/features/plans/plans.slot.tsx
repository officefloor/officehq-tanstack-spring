import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { usePersonRowAction } from '../people/rowAction';
import { plansKey, usePlans, type Plan } from './plans';
import { useFigures } from '../locale/locale';

function PlansHead() {
  return <th>Plans</th>;
}

type PlanBody = { amount: string; start: string; every: string; day: string; end: string; sheet: string };

// A person's plans, a line each with how many claims it has made so far and its next five dates after the sheet's
// today (on or before the end), and the form that adds one: an amount, a
// start date (blank: the sheet's today), either every N days (a whole number, at least 1) or monthly on a day of the
// month (1 to 31; a day beyond a month's length falls on its last day) — the other left blank — and an end date not
// before the start; and optionally one of the sheet's descendants (a sheet id), whose person of the same name the
// plan's claims are then generated for, by that sheet's rules.
function PersonPlans({ sheet, personId }: { sheet: string; personId: number }) {
  const qc = useQueryClient();
  const plans = usePlans(sheet);
  const mine = (plans.data ?? []).filter((p) => p.personId === personId);
  const [form, setForm] = useState<PlanBody>({ amount: '', start: '', every: '', day: '', end: '', sheet: '' });
  const once = useSubmitOnce();
  const add = useMutation({
    mutationFn: (body: PlanBody) =>
      postJson<Plan>(`/api/sheets/${encodeURIComponent(sheet)}/people/${personId}/plans`, body),
    onSuccess: async () => {
      setForm({ amount: '', start: '', every: '', day: '', end: '', sheet: '' });
      await qc.invalidateQueries({ queryKey: plansKey(sheet) });
    },
  });
  const rowActionTaken = usePersonRowAction(sheet, personId, add.reset);
  const field = (key: keyof PlanBody, placeholder: string) => (
    <input
      data-testid={`plan-form-${key}`}
      placeholder={placeholder}
      size={10}
      value={form[key]}
      onChange={(e) => {
        setForm({ ...form, [key]: e.target.value });
        add.reset();
      }}
    />
  );

  return (
    <td>
      {mine.length > 0 && (
        <ul>
          {mine.map((p) => (
            <PlanLine key={p.id} sheet={sheet} plan={p} />
          ))}
        </ul>
      )}
      <form
        onSubmit={(e) => {
          e.preventDefault();
          once(() => {
            add.reset();
            rowActionTaken();
            return add.mutateAsync({
              amount: form.amount.trim(),
              start: form.start.trim(),
              every: form.every.trim(),
              day: form.day.trim(),
              end: form.end.trim(),
              sheet: form.sheet.trim(),
            });
          });
        }}
      >
        {field('amount', 'amount')}
        {field('start', 'start YYYY-MM-DD')}
        {field('every', 'every N days')}
        {field('day', 'or day of month')}
        {field('end', 'end YYYY-MM-DD')}
        {field('sheet', 'descendant sheet id')}
        <button type="submit" data-testid="plan-form-submit" disabled={add.isPending}>
          Add plan
        </button>
        {add.isError && (
          <span data-testid="plan-error" role="alert">
            {' '}Enter an amount of 0.00 or more with up to two decimals, real dates as YYYY-MM-DD with the end not
            before the start, either every as a whole number of days, at least 1, or a day of the month from 1 to 31, and
            a sheet left blank or one of this sheet's descendants.
          </span>
        )}
      </form>
    </td>
  );
}

// One plan: its amount, dates, how many claims it has made, its next dates, whether it is paused, and the buttons that
// pause it (from the sheet's today) and resume it. Pausing a paused plan or resuming a running one is refused. Its
// amount can be changed (0.00 or more with up to two decimals): the claims generated from then on take the new amount,
// those already generated that are still DRAFT take it too (each edited as the claim form would), and the plan lists
// its changes, oldest first, as "<date> amount=<amount>".
function PlanLine({ sheet, plan: p }: { sheet: string; plan: Plan }) {
  const fig = useFigures();
  const qc = useQueryClient();
  const once = useSubmitOnce();
  const [amount, setAmount] = useState('');
  const act = useMutation({
    mutationFn: (what: 'pause' | 'resume' | 'amount') =>
      what === 'amount'
        ? postJson<void>(`/api/sheets/${encodeURIComponent(sheet)}/plans/${p.id}/amount`, { amount: amount.trim() })
        : postJson<void>(`/api/sheets/${encodeURIComponent(sheet)}/plans/${p.id}/${what}`, {}),
    onSuccess: async (_d, what) => {
      if (what === 'amount') setAmount('');
      // a new amount reaches the plan's DRAFT claims too: the whole sheet is re-read
      await qc.invalidateQueries({ queryKey: what === 'amount' ? ['sheet', sheet] : plansKey(sheet) });
    },
  });
  const rowActionTaken = usePersonRowAction(sheet, p.personId, act.reset);
  const press = (what: 'pause' | 'resume' | 'amount') =>
    once(() => {
      act.reset();
      rowActionTaken();
      return act.mutateAsync(what);
    });

  return (
    <li data-testid={`plan-row-${p.id}`}>
      <span data-testid="plan-amount-shown">{fig(p.amount)}</span> from {p.start}{' '}
      {p.day != null ? `monthly on day ${p.day}` : `every ${p.every} days`} to {p.end}
      {p.sheet != null && <> on sheet {p.sheet}</>}
      {' '}— made <span data-testid="plan-generated">{p.generated}</span>
      {' '}— next: <span data-testid="plan-next-dates">{p.nextDates.join(', ')}</span>
      {' '}— paused: <span data-testid="plan-paused">{p.paused ? 'yes' : 'no'}</span>{' '}
      <button type="button" data-testid="plan-pause" disabled={act.isPending} onClick={() => press('pause')}>
        Pause
      </button>{' '}
      <button type="button" data-testid="plan-resume" disabled={act.isPending} onClick={() => press('resume')}>
        Resume
      </button>{' '}
      <input
        data-testid="plan-amount"
        placeholder="new amount"
        size={8}
        value={amount}
        onChange={(e) => {
          setAmount(e.target.value);
          act.reset();
        }}
      />{' '}
      <button type="button" data-testid="plan-amount-save" disabled={act.isPending} onClick={() => press('amount')}>
        Save amount
      </button>
      {act.isError && (
        <span data-testid="plan-error" role="alert">
          {' '}
          {act.variables === 'amount'
            ? 'Enter an amount of 0.00 or more with up to two decimals.'
            : act.variables === 'pause'
              ? 'The plan is already paused.'
              : 'The plan is not paused.'}
        </span>
      )}
      {p.changes.length > 0 && (
        <ul>
          {p.changes.map((c, i) => (
            <li key={i} data-testid="plan-change-line">
              {c.date} amount={c.amount}
            </li>
          ))}
        </ul>
      )}
    </li>
  );
}

type Generated = { made: number };

// Makes, for every plan on the sheet in the order they were added, a DRAFT claim of the plan's amount for each plan
// date up to its end and the sheet's today that has none yet, by the claim form's rules (a date the form refuses is
// skipped and tried again next time). Shows how many were made; the count is cleared while a new press runs.
function GeneratePlans({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const once = useSubmitOnce();
  const run = useMutation({
    mutationFn: () => postJson<Generated>(`/api/sheets/${encodeURIComponent(sheet)}/plans/generate`, {}),
    // the count shows once the claims and plans it made are re-read from the store and on the screen
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });

  return (
    <p>
      <button
        type="button"
        data-testid="plan-generate"
        disabled={run.isPending}
        onClick={() =>
          once(() => {
            run.reset();
            return run.mutateAsync();
          })
        }
      >
        Generate plan claims
      </button>
      {run.isSuccess && (
        <>
          {' '}Made: <strong data-testid="plan-generated-count">{run.data.made}</strong>
        </>
      )}
      {run.isError && (
        <span data-testid="plan-generate-error" role="alert">
          {' '}The plans' claims could not be generated.
        </span>
      )}
    </p>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 21, Component: PlansHead }),
  PersonCells.fill({ order: 21, Component: PersonPlans }),
  HomePage.fill({ order: 17.5, Component: GeneratePlans }),
];
