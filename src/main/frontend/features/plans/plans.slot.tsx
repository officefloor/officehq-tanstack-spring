import { useFigure } from '../locale/useLocale';
import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import type { Person } from '../people/usePeople';
import { useRowAction } from '../people/useRowAction';
import { plansKey, usePlans, type Plan } from './usePlans';

type PlanBody = { amount: string; start: string; every: string | null; day: string | null; end: string; sheet: string | null; user: string };

/**
 * One plan: its terms, how many claims it has made, its next dates, whether it is paused, and the
 * pause / resume buttons (a plan paused on a day skips its dates from that day until the day it is
 * resumed). Pausing a paused plan, or resuming a running one, is refused with the plan's error,
 * which goes as soon as the next action on the person's row is taken.
 */
function PlanItem({ sheetId, user, personId, plan: p }: { sheetId: string; user: string; personId: number; plan: Plan }) {
  const fig = useFigure();
  const queryClient = useQueryClient();
  const [act, submit] = useSubmitOnce({
    mutationFn: ({ to, ...body }: { to: 'pause' | 'resume'; user: string }) =>
      postJson(`/api/sheets/${encodeURIComponent(sheetId)}/plans/${p.id}/${to}`, body),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: plansKey(sheetId) });
    },
  });
  const taken = useRowAction(personId, act.reset);
  const press = (to: 'pause' | 'resume') => () => {
    taken();
    submit({ to, user });
  };
  const [amount, setAmount] = useState('');
  const [change, submitChange] = useSubmitOnce({
    mutationFn: (body: { amount: string; user: string }) =>
      postJson(`/api/sheets/${encodeURIComponent(sheetId)}/plans/${p.id}/amount`, body),
    onSuccess: async () => {
      // Its DRAFT claims took the new amount too.
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
      setAmount('');
    },
  });
  const changeTaken = useRowAction(personId, change.reset);
  return (
    <li data-testid={`plan-row-${p.id}`}>
      <span data-testid="plan-amount-shown">{fig(Number(p.amount).toFixed(2))}</span> from <span data-testid="plan-start">{p.start}</span>{' '}
      {p.day != null ? (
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
          {' '}for sheet <span data-testid="plan-sheet">{p.sheet}</span>
        </>
      )}
      ; made{' '}
      <span data-testid="plan-generated">{p.generated}</span>; next{' '}
      <span data-testid="plan-next-dates">{p.nextDates}</span>; paused{' '}
      <span data-testid="plan-paused">{p.paused ? 'yes' : 'no'}</span>{' '}
      <button type="button" data-testid="plan-pause" disabled={act.isPending} onClick={press('pause')}>
        Pause
      </button>{' '}
      <button type="button" data-testid="plan-resume" disabled={act.isPending} onClick={press('resume')}>
        Resume
      </button>
      {act.isError && (
        <span role="alert" data-testid="plan-error">
          {' '}The plan could not be {act.variables?.to === 'resume' ? 'resumed: it is not paused' : 'paused: it is already paused'}.
        </span>
      )}
      <form
        onSubmit={(e) => {
          e.preventDefault();
          changeTaken();
          submitChange({ amount: amount.trim(), user });
        }}
      >
        <input
          data-testid="plan-amount"
          aria-label="New plan amount"
          placeholder="new amount"
          size={8}
          value={amount}
          onChange={(e) => {
            setAmount(e.target.value);
            change.reset();
          }}
        />{' '}
        <button type="submit" data-testid="plan-amount-save" disabled={change.isPending}>
          Change amount
        </button>
        {change.isError && (
          <span role="alert" data-testid="plan-error">
            {' '}The plan's amount could not be changed: it needs an amount of 0.00 or more with at most two decimals.
          </span>
        )}
      </form>
      <ul>
        {p.changes.map((c, i) => (
          <li key={i} data-testid="plan-change-line">
            {c.date} amount={Number(c.amount).toFixed(2)}
          </li>
        ))}
      </ul>
    </li>
  );
}

/**
 * A person's plans (amount, start, every N days or monthly on a day of the month, end, and how many
 * claims each has made so far, and its next five dates after the sheet's today), and the form that adds one: fill either every N days or the day of
 * the month. An end before the start, or a bad amount, interval or day, is refused
 * with the row's plan error, which goes as soon as the form is changed or submitted again.
 */
function PersonPlans({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const fig = useFigure();
  const plans = (usePlans(sheetId).data ?? []).filter((p) => p.personId === person.id);
  const [amount, setAmount] = useState('');
  const [start, setStart] = useState('');
  const [every, setEvery] = useState('');
  const [day, setDay] = useState('');
  const [end, setEnd] = useState('');
  const [sheet, setSheet] = useState('');
  const queryClient = useQueryClient();
  const [add, submit] = useSubmitOnce({
    mutationFn: (body: PlanBody) =>
      postJson(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/plans`, body),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: plansKey(sheetId) });
      setAmount('');
      setStart('');
      setEvery('');
      setDay('');
      setEnd('');
      setSheet('');
    },
  });
  const taken = useRowAction(person.id, add.reset);
  const field = (set: (v: string) => void) => (e: React.ChangeEvent<HTMLInputElement>) => {
    set(e.target.value);
    add.reset();
  };

  return (
    <td>
      <ul>
        {plans.map((p) => (
          <PlanItem key={p.id} sheetId={sheetId} user={user} personId={person.id} plan={p} />
        ))}
      </ul>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          taken();
          submit({ amount: amount.trim(), start: start.trim(), every: every.trim() || null, day: day.trim() || null, end: end.trim(), sheet: sheet.trim() || null, user });
        }}
      >
        <input data-testid="plan-form-amount" aria-label="Plan amount" placeholder="amount" size={8} value={amount} onChange={field(setAmount)} />{' '}
        <input type="date" data-testid="plan-form-start" aria-label="Plan start" value={start} onChange={field(setStart)} />{' '}
        <input data-testid="plan-form-every" aria-label="Plan every N days" placeholder="every N days" size={4} value={every} onChange={field(setEvery)} />{' '}
        <input data-testid="plan-form-day" aria-label="Plan monthly on day" placeholder="or day of month" size={4} value={day} onChange={field(setDay)} />{' '}
        <input type="date" data-testid="plan-form-end" aria-label="Plan end" value={end} onChange={field(setEnd)} />{' '}
        <input data-testid="plan-form-sheet" aria-label="Plan sheet (a descendant)" placeholder="for sheet (optional)" size={10} value={sheet} onChange={field(setSheet)} />{' '}
        <button type="submit" data-testid="plan-form-submit" disabled={add.isPending}>
          Add plan
        </button>
        {add.isError && (
          <span role="alert" data-testid="plan-error">
            {' '}The plan could not be added: it needs an amount of 0.00 or more with at most two decimals, a start,
            either every N days (a whole number, 1 or more) or a day of the month (1 to 31), and an end not
            before the start; a sheet it names must be one of this sheet's descendants.
          </span>
        )}
      </form>
    </td>
  );
}

/**
 * The generate button: for every plan, in the order they were added, a DRAFT claim with the plan's
 * amount for each plan date up to its end and the sheet's today that has none yet (a date the claim
 * form refuses is skipped and tried again next time). Shows how many were made; the count goes
 * while the next press runs.
 */
function GeneratePlans({ sheetId, user }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [generate, submit] = useSubmitOnce({
    mutationFn: (body: { user: string }) =>
      postJson<{ generated: number }>(`/api/sheets/${encodeURIComponent(sheetId)}/plans/generate`, body),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });

  return (
    <section>
      <h3>Plans</h3>
      <button type="button" data-testid="plan-generate" disabled={generate.isPending} onClick={() => submit({ user })}>
        Generate planned claims
      </button>
      {generate.isSuccess && (
        <>
          {' '}Made: <strong data-testid="plan-generated-count">{generate.data.generated}</strong>
        </>
      )}
      {generate.isError && (
        <span role="alert" data-testid="plan-generate-error"> The planned claims could not be generated.</span>
      )}
    </section>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 45, Component: () => <th>Plans</th> }),
  PersonCells.fill({ order: 45, Component: PersonPlans }),
  SheetBody.fill({ order: 23.5, Component: GeneratePlans }),
];
