import { useState } from 'react';
import type { ChangeEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { PersonDetail } from '../../slots/defs/personColumns';
import { postJson } from '../../api/http';
import { useRowAction } from '../../query/rowAction';
import { useSubmitOnce } from '../../query/submitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import type { Person } from '../people/people';
import { plansKey, usePlans } from './plans';
import type { PlanRow } from './plans';

// Plans: under a person's row, their plans (each with how many claims it has made so far) and a form
// that adds one — an amount, a start (blank: the sheet's today), every N days or a day of the month
// (monthly; one of the two), an end and optionally a descendant sheet (its claims are then made for the
// person of the same name on that sheet; a sheet that is not a descendant is refused). A generate
// button on the screen makes (skipping plan dates a pause covers) the plans' due DRAFT claims and shows how many were made.

type Form = { amount: string; start: string; every: string; day: string; end: string; sheet: string };
const EMPTY: Form = { amount: '', start: '', every: '', day: '', end: '', sheet: '' };

// One plan: what it makes, whether it is paused, and buttons that pause and resume it (pausing a
// paused plan or resuming a running one is refused and shows the plan's error), an entry and a save
// button that change its amount from now on and on its DRAFT claims (a bad amount is refused), and its changes, oldest first.
function PlanItem({ plan: p }: { plan: PlanRow }) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const pause = useMutation({
    mutationFn: (on: boolean) =>
      postJson<void>(`/api/sheets/${encodeURIComponent(sheet)}/plans/${p.id}/${on ? 'pause' : 'resume'}`, { by: user }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: plansKey(sheet) });
    },
  });
  const run = useRowAction(`plan-${p.id}`, pause);
  const [amount, setAmount] = useState('');
  const changeAmount = useMutation({
    mutationFn: (a: string) =>
      postJson<void>(`/api/sheets/${encodeURIComponent(sheet)}/plans/${p.id}/amount`, { amount: a.trim(), by: user }),
    onSuccess: async () => {
      setAmount('');
      // the plan's DRAFT claims take the new amount too: the sheet's claims and totals are re-read
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const runAmount = useRowAction(`plan-${p.id}`, changeAmount);
  return (
    <li data-testid={`plan-row-${p.id}`}>
      Plan {p.amount} from {p.start} {p.day != null ? `monthly on day ${p.day}` : `every ${p.every} days`} to {p.end}
      {p.sheet ? ` on sheet ${p.sheet}` : ''};
      made{' '}
      <span data-testid="plan-generated">{p.generated}</span>; next{' '}
      <span data-testid="plan-next-dates">{p.nextDates.join(', ')}</span>; paused{' '}
      <span data-testid="plan-paused">{p.paused ? 'yes' : 'no'}</span>{' '}
      <button type="button" data-testid="plan-pause" disabled={pause.isPending} onClick={() => run(true)}>
        Pause
      </button>
      <button type="button" data-testid="plan-resume" disabled={pause.isPending} onClick={() => run(false)}>
        Resume
      </button>
      <input
        data-testid="plan-amount"
        placeholder="new amount"
        value={amount}
        onChange={(e) => {
          setAmount(e.target.value);
          changeAmount.reset();
        }}
      />
      <button type="button" data-testid="plan-amount-save" disabled={changeAmount.isPending} onClick={() => runAmount(amount)}>
        Save amount
      </button>
      {pause.isError && <span data-testid="plan-error"> The plan could not be {pause.variables ? 'paused' : 'resumed'}.</span>}
      {changeAmount.isError && <span data-testid="plan-error"> The plan's amount could not be changed.</span>}
      {p.changes.length > 0 && (
        <ul>
          {p.changes.map((c, i) => (
            <li key={i} data-testid="plan-change-line">{`${c.date} amount=${c.amount}`}</li>
          ))}
        </ul>
      )}
    </li>
  );
}

function PersonPlans({ person }: { person: Person }) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const { data } = usePlans();
  const mine = (data ?? []).filter((p) => p.personId === person.id);
  const [form, setForm] = useState<Form>(EMPTY);
  const add = useMutation({
    mutationFn: (f: Form) =>
      postJson<PlanRow>(`/api/sheets/${encodeURIComponent(sheet)}/people/${person.id}/plans`, {
        amount: f.amount.trim(),
        start: f.start.trim(),
        every: f.every.trim(),
        day: f.day.trim(),
        end: f.end.trim(),
        sheet: f.sheet.trim(),
        by: user,
      }),
    onSuccess: async () => {
      setForm(EMPTY);
      await queryClient.invalidateQueries({ queryKey: plansKey(sheet) });
    },
  });
  const run = useRowAction(`person-${person.id}`, add);
  const change = (field: keyof Form) => (e: ChangeEvent<HTMLInputElement>) => {
    setForm((f) => ({ ...f, [field]: e.target.value }));
    add.reset();
  };

  return (
    <div data-testid="plans">
      {mine.length > 0 && (
        <ul>
          {mine.map((p) => (
            <PlanItem key={p.id} plan={p} />
          ))}
        </ul>
      )}
      <input data-testid="plan-form-amount" placeholder="plan amount" value={form.amount} onChange={change('amount')} />
      <input data-testid="plan-form-start" placeholder="start yyyy-mm-dd" value={form.start} onChange={change('start')} />
      <input data-testid="plan-form-every" placeholder="every N days" value={form.every} onChange={change('every')} />
      <input data-testid="plan-form-day" placeholder="or day of month 1-31" value={form.day} onChange={change('day')} />
      <input data-testid="plan-form-end" placeholder="end yyyy-mm-dd" value={form.end} onChange={change('end')} />
      <input data-testid="plan-form-sheet" placeholder="descendant sheet (optional)" value={form.sheet} onChange={change('sheet')} />
      <button type="button" data-testid="plan-form-submit" disabled={add.isPending} onClick={() => run(form)}>
        Add plan
      </button>
      {add.isError && (
        <span data-testid="plan-error"> The plan could not be added (check the amount, interval or day of the month, dates and sheet).</span>
      )}
    </div>
  );
}

function GeneratePlans() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const generate = useMutation({
    mutationFn: () =>
      postJson<{ made: number }>(`/api/sheets/${encodeURIComponent(sheet)}/plans/generate`, { by: user }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const submit = useSubmitOnce(generate);
  if (!user || !sheet) return null;
  return (
    <section data-testid="plan-generate-panel">
      <button type="button" data-testid="plan-generate" disabled={generate.isPending} onClick={() => submit(undefined)}>
        Generate plan claims
      </button>{' '}
      Made <strong data-testid="plan-generated-count">{generate.isSuccess ? generate.data.made : ''}</strong>
      {generate.isError && <span data-testid="plan-generate-error"> The plans could not be generated.</span>}
    </section>
  );
}

export const contributions = [
  PersonDetail.fill({ order: 20, Component: PersonPlans }),
  HomeMain.fill({ order: 9.7, Component: GeneratePlans }),
];
