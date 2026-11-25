import { Fig } from '../locale/locale';
import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../api/once';
import { useCurrentUser } from '../session/session';
import { addPlan, changePlanAmount, pausePlan, plansKey, usePlans } from './plans';
import type { PlanInput } from './plans';
import { sheetKey } from '../sheet/sheet';

const EMPTY: PlanInput = { amount: '', start: '', every: '', day: '', end: '', sheet: '' };

// A person's plans, each with how many claims it has made so far, and a form adding one: an
// amount, a start (blank: the sheet's today), every N days or a day of the month, and an end. A bad
// amount, interval or day, neither or both of an interval and a day, an end before the start, or a
// sheet that is not one of this sheet's descendants, is refused with the error beside the form. A
// plan naming a sheet makes its claims there, for the person of the same name.
export function PersonPlans({ sheetId, personId }: { sheetId: string; personId: number }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const plans = (usePlans(sheetId).data ?? []).filter((p) => p.personId === personId);
  const [form, setForm] = useState<PlanInput>(EMPTY);
  const submitOnce = useSubmitOnce();
  const add = useMutation({
    mutationFn: (p: PlanInput) => addPlan(sheetId, personId, p, user),
    onSuccess: async () => {
      setForm(EMPTY);
      await queryClient.invalidateQueries({ queryKey: plansKey(sheetId) });
    },
  });
  // Pausing or resuming a plan; the refused one's id shows its error, cleared by the next action.
  const pause = useMutation({
    mutationFn: ({ planId, on }: { planId: number; on: boolean }) => pausePlan(sheetId, planId, on, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: plansKey(sheetId) });
    },
  });
  // Changing a plan's amount: the entry per plan; the refused one's id shows its error.
  const [amounts, setAmounts] = useState<Record<number, string>>({});
  const amount = useMutation({
    mutationFn: ({ planId, value }: { planId: number; value: string }) =>
      changePlanAmount(sheetId, planId, value, user),
    onSuccess: async (_p, { planId }) => {
      setAmounts((a) => ({ ...a, [planId]: '' }));
      // The plan's DRAFT claims take the new amount too: the whole sheet is re-read.
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
    },
  });
  const amountAction = (planId: number) =>
    submitOnce(() => {
      amount.reset();
      pause.reset();
      add.reset();
      return amount.mutateAsync({ planId, value: amounts[planId] ?? '' });
    });
  const pauseAction = (planId: number, on: boolean) =>
    submitOnce(() => {
      pause.reset();
      amount.reset();
      add.reset();
      return pause.mutateAsync({ planId, on });
    });
  const change = (patch: Partial<PlanInput>) => {
    setForm((f) => ({ ...f, ...patch }));
    add.reset();
    pause.reset();
    amount.reset();
  };
  return (
    <div data-testid="person-plans">
      <ul>
        {plans.map((p) => (
          <li key={p.id} data-testid={`plan-row-${p.id}`}>
            <span data-testid="plan-amount-shown"><Fig v={p.amount} /></span>{' from '}
            <span data-testid="plan-start">{p.start}</span>
            {p.day != null ? (
              <>{' monthly on day '}<span data-testid="plan-day">{p.day}</span>{' to '}</>
            ) : (
              <>{' every '}<span data-testid="plan-every">{p.every}</span>{' days to '}</>
            )}
            <span data-testid="plan-end">{p.end}</span>
            {p.sheet != null && <>{' on sheet '}<span data-testid="plan-sheet">{p.sheet}</span></>}
            {' · made '}
            <span data-testid="plan-generated">{p.generated}</span>{' · next '}
            <span data-testid="plan-next-dates">{p.nextDates.join(', ')}</span>{' · paused '}
            <span data-testid="plan-paused">{p.paused ? 'yes' : 'no'}</span>{' '}
            <button type="button" data-testid="plan-pause" disabled={pause.isPending}
              onClick={() => pauseAction(p.id, true)}>Pause</button>{' '}
            <button type="button" data-testid="plan-resume" disabled={pause.isPending}
              onClick={() => pauseAction(p.id, false)}>Resume</button>
            <input data-testid="plan-amount" placeholder="New amount" aria-label="Plan new amount"
              value={amounts[p.id] ?? ''}
              onChange={(e) => {
                const v = e.target.value;
                setAmounts((a) => ({ ...a, [p.id]: v }));
                amount.reset();
              }} />{' '}
            <button type="button" data-testid="plan-amount-save" disabled={amount.isPending}
              onClick={() => amountAction(p.id)}>Save amount</button>
            {amount.isError && amount.variables?.planId === p.id && (
              <span data-testid="plan-error" role="alert">
                A plan's amount is 0.00 or more with up to two decimals.
              </span>
            )}
            <ul data-testid="plan-changes">
              {p.changes.map((c, i) => (
                <li key={i} data-testid="plan-change-line">{c.on} amount={c.amount}</li>
              ))}
            </ul>
            {pause.isError && pause.variables?.planId === p.id && (
              <span data-testid="plan-error" role="alert">
                {pause.variables.on ? 'The plan is already paused.' : 'The plan is not paused.'}
              </span>
            )}
          </li>
        ))}
      </ul>
      <form
        data-testid="plan-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            add.reset();
            pause.reset();
            amount.reset();
            return add.mutateAsync(form);
          });
        }}
      >
        <input data-testid="plan-form-amount" placeholder="Amount" aria-label="Plan amount" value={form.amount}
          onChange={(e) => change({ amount: e.target.value })} />{' '}
        <input data-testid="plan-form-start" type="date" aria-label="Plan start" value={form.start}
          onChange={(e) => change({ start: e.target.value })} />{' '}
        <input data-testid="plan-form-every" placeholder="Every N days" aria-label="Plan every N days" value={form.every}
          onChange={(e) => change({ every: e.target.value })} />{' or '}
        <input data-testid="plan-form-day" placeholder="Day of month" aria-label="Plan day of the month" value={form.day}
          onChange={(e) => change({ day: e.target.value })} />{' '}
        <input data-testid="plan-form-end" type="date" aria-label="Plan end" value={form.end}
          onChange={(e) => change({ end: e.target.value })} />{' '}
        <input data-testid="plan-form-sheet" placeholder="Sheet (optional)" aria-label="Plan sheet" value={form.sheet}
          onChange={(e) => change({ sheet: e.target.value })} />{' '}
        <button type="submit" data-testid="plan-form-submit" disabled={add.isPending}>
          Add plan
        </button>
        {add.isError && (
          <span data-testid="plan-error" role="alert">
            A plan needs an amount of 0.00 or more with up to two decimals, either every N days as a whole
            number of at least 1 or a day of the month from 1 to 31, an end not before its start, and any sheet
            named must be one of this sheet's descendants.
          </span>
        )}
      </form>
    </div>
  );
}
