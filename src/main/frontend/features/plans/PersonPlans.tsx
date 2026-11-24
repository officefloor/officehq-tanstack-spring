import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../api/once';
import { useCurrentUser } from '../session/session';
import { addPlan, plansKey, usePlans } from './plans';
import type { PlanInput } from './plans';

const EMPTY: PlanInput = { amount: '', start: '', every: '', end: '' };

// A person's plans, each with how many claims it has made so far, and a form adding one: an
// amount, a start (blank: the sheet's today), every N days and an end. A bad amount or interval, or
// an end before the start, is refused with the error beside the form.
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
  const change = (patch: Partial<PlanInput>) => {
    setForm((f) => ({ ...f, ...patch }));
    add.reset();
  };
  return (
    <div data-testid="person-plans">
      <ul>
        {plans.map((p) => (
          <li key={p.id} data-testid={`plan-row-${p.id}`}>
            <span data-testid="plan-amount-shown">{p.amount}</span>{' from '}
            <span data-testid="plan-start">{p.start}</span>{' every '}
            <span data-testid="plan-every">{p.every}</span>{' days to '}
            <span data-testid="plan-end">{p.end}</span>{' · made '}
            <span data-testid="plan-generated">{p.generated}</span>
          </li>
        ))}
      </ul>
      <form
        data-testid="plan-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            add.reset();
            return add.mutateAsync(form);
          });
        }}
      >
        <input data-testid="plan-form-amount" placeholder="Amount" aria-label="Plan amount" value={form.amount}
          onChange={(e) => change({ amount: e.target.value })} />{' '}
        <input data-testid="plan-form-start" type="date" aria-label="Plan start" value={form.start}
          onChange={(e) => change({ start: e.target.value })} />{' '}
        <input data-testid="plan-form-every" placeholder="Every N days" aria-label="Plan every N days" value={form.every}
          onChange={(e) => change({ every: e.target.value })} />{' '}
        <input data-testid="plan-form-end" type="date" aria-label="Plan end" value={form.end}
          onChange={(e) => change({ end: e.target.value })} />{' '}
        <button type="submit" data-testid="plan-form-submit" disabled={add.isPending}>
          Add plan
        </button>
        {add.isError && (
          <span data-testid="plan-error" role="alert">
            A plan needs an amount of 0.00 or more with up to two decimals, every N days as a whole number
            of at least 1, and an end not before its start.
          </span>
        )}
      </form>
    </div>
  );
}
