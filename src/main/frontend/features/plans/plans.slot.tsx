import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { usePersonRowAction } from '../people/usePersonRowAction';
import type { PersonView } from '../people/usePeople';
import { plansKey, usePlans, type PlanView } from './usePlans';

type Fields = { amount: string; start: string; every: string; day: string; end: string; sheet: string };
const EMPTY: Fields = { amount: '', start: '', every: '', day: '', end: '', sheet: '' };
// An amount the claim form takes for a claim that corrects nothing: at most two decimals, not negative.
const AMOUNT = /^\d+(\.\d{1,2})?$/;
const NUMBER = /^\d+$/;
const DATE = /^\d{4}-\d{2}-\d{2}$/;

function PlansHead() {
  return <th>Plans</th>;
}

// One plan, with an entry and button that change its amount (the claims generated from then on take
// it; each change is listed, oldest first, as <date> amount=<amount>), and buttons that pause it (its
// dates from the sheet's today on are skipped, not postponed) and resume it (its dates from the sheet's
// today on are made again). A bad amount, pausing a paused plan or resuming a running one is refused,
// shown on the plan.
function PlanRow({ sheetId, user, personId, plan: p }: { sheetId: string; user: string; personId: number; plan: PlanView }) {
  const queryClient = useQueryClient();
  const [pausing, setPausing] = useState<'pause' | 'resume'>('pause');
  const toggle = useSingleFlightMutation({
    mutationFn: (what: 'pause' | 'resume') =>
      postJson<void>(`/api/sheets/${encodeURIComponent(sheetId)}/plans/${p.id}/${what}`, { user }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
  const [amount, setAmount] = useState('');
  const changeAmount = useSingleFlightMutation({
    mutationFn: (value: string) => {
      const a = value.trim();
      if (!AMOUNT.test(a)) return Promise.reject(new Error('invalid amount'));
      return postJson<void>(`/api/sheets/${encodeURIComponent(sheetId)}/plans/${p.id}/amount`, { amount: a, user });
    },
    onSuccess: async () => {
      setAmount('');
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
  const resetAll = () => {
    toggle.reset();
    changeAmount.reset();
  };
  const announce = usePersonRowAction(personId, resetAll);
  const act = (what: 'pause' | 'resume') => {
    announce();
    resetAll();
    setPausing(what);
    toggle.mutate(what);
  };
  const saveAmount = () => {
    announce();
    resetAll();
    changeAmount.mutate(amount);
  };

  return (
    <li data-testid={`plan-row-${p.id}`}>
      <span data-testid="plan-amount-shown">{p.amount}</span>{' '}
      {p.day != null ? (
        <>
          monthly on day <span data-testid="plan-day">{p.day}</span>
        </>
      ) : (
        <>
          every <span data-testid="plan-every">{p.every}</span> days
        </>
      )}{' '}
      from{' '}
      <span data-testid="plan-start">{p.start}</span> to <span data-testid="plan-end">{p.end}</span>
      {p.sheet ? (
        <>
          {' '}on sheet <span data-testid="plan-sheet">{p.sheet}</span>
        </>
      ) : null}
      ; made{' '}
      <span data-testid="plan-generated">{p.generated}</span>; next{' '}
      <span data-testid="plan-next-dates">{(p.nextDates ?? []).join(', ')}</span>; paused{' '}
      <span data-testid="plan-paused">{p.paused ? 'yes' : 'no'}</span>{' '}
      <button type="button" data-testid="plan-pause" disabled={toggle.isPending} onClick={() => act('pause')}>
        Pause
      </button>{' '}
      <button type="button" data-testid="plan-resume" disabled={toggle.isPending} onClick={() => act('resume')}>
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
          changeAmount.reset();
        }}
      />{' '}
      <button type="button" data-testid="plan-amount-save" disabled={changeAmount.isPending} onClick={saveAmount}>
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
      {changeAmount.isError && (
        <p role="alert" data-testid="plan-error">
          A plan's amount must not be negative and have at most two decimals.
        </p>
      )}
      {toggle.isError && (
        <p role="alert" data-testid="plan-error">
          {pausing === 'pause' ? 'The plan is already paused.' : 'The plan is not paused.'}
        </p>
      )}
    </li>
  );
}

// The person's plans (each with how many claims it has made so far) and a form that adds one: an
// amount, a start date (blank: the sheet's today), either every N days (at least 1) or a day of the
// month (1 to 31, monthly), and an end date. An end before the start, a bad amount, interval or day, or
// both or neither of every and day, is refused, shown on the row. A plan may name one of the sheet's
// descendants: its claims are then made there, for the person of the same name; any other sheet is refused.
function PersonPlans({ sheetId, user, person }: { sheetId: string; user: string; person: PersonView }) {
  const plans = usePlans(sheetId);
  const [fields, setFields] = useState<Fields>(EMPTY);
  const queryClient = useQueryClient();

  const add = useSingleFlightMutation({
    mutationFn: (f: Fields) => {
      const body = {
        amount: f.amount.trim(),
        start: f.start.trim(),
        every: f.every.trim(),
        day: f.day.trim(),
        end: f.end.trim(),
        sheet: f.sheet.trim(),
        user,
      };
      if (!AMOUNT.test(body.amount)) return Promise.reject(new Error('invalid amount'));
      if ((body.every === '') === (body.day === '')) return Promise.reject(new Error('every or day'));
      if (body.every !== '' && (!NUMBER.test(body.every) || Number(body.every) < 1)) {
        return Promise.reject(new Error('invalid interval'));
      }
      if (body.day !== '' && (!NUMBER.test(body.day) || Number(body.day) < 1 || Number(body.day) > 31)) {
        return Promise.reject(new Error('invalid day'));
      }
      if (!DATE.test(body.end) || (body.start !== '' && !DATE.test(body.start))) {
        return Promise.reject(new Error('invalid date'));
      }
      if (body.start !== '' && body.end < body.start) return Promise.reject(new Error('end before start'));
      return postJson<PlanView>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/plans`, body);
    },
    onSuccess: async () => {
      setFields(EMPTY);
      await queryClient.invalidateQueries({ queryKey: plansKey(sheetId) });
    },
  });

  const announce = usePersonRowAction(person.id, add.reset);

  const change = (f: Partial<Fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    add.reset();
  };

  const mine = (plans.data ?? []).filter((p) => p.personId === person.id);

  return (
    <td>
      <ul>
        {mine.map((p) => (
          <PlanRow key={p.id} sheetId={sheetId} user={user} personId={person.id} plan={p} />
        ))}
      </ul>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          announce();
          add.reset();
          add.mutate(fields);
        }}
      >
        <input
          data-testid="plan-form-amount"
          aria-label="Plan amount"
          placeholder="Amount"
          inputMode="decimal"
          value={fields.amount}
          onChange={(e) => change({ amount: e.target.value })}
        />{' '}
        <input
          data-testid="plan-form-start"
          aria-label="Plan start"
          placeholder="Start (yyyy-mm-dd)"
          value={fields.start}
          onChange={(e) => change({ start: e.target.value })}
        />{' '}
        <input
          data-testid="plan-form-every"
          aria-label="Plan every N days"
          placeholder="Every N days"
          inputMode="numeric"
          value={fields.every}
          onChange={(e) => change({ every: e.target.value })}
        />{' '}
        <input
          data-testid="plan-form-day"
          aria-label="Plan day of the month"
          placeholder="Or day of month (1-31)"
          inputMode="numeric"
          value={fields.day}
          onChange={(e) => change({ day: e.target.value })}
        />{' '}
        <input
          data-testid="plan-form-end"
          aria-label="Plan end"
          placeholder="End (yyyy-mm-dd)"
          value={fields.end}
          onChange={(e) => change({ end: e.target.value })}
        />{' '}
        <input
          data-testid="plan-form-sheet"
          aria-label="Plan sheet"
          placeholder="Descendant sheet (optional)"
          value={fields.sheet}
          onChange={(e) => change({ sheet: e.target.value })}
        />{' '}
        <button type="submit" data-testid="plan-form-submit" disabled={add.isPending}>
          Add plan
        </button>
      </form>
      {add.isError && (
        <p role="alert" data-testid="plan-error">
          A plan needs an amount (not negative) with at most two decimals, either every 1 day or more or a day of
          the month from 1 to 31, an end not before its start, and a sheet (if any) that is one of this sheet's descendants.
        </p>
      )}
    </td>
  );
}

type GenerateResult = { made: number };

// Generates the plans' claims: for every plan in the order added, a DRAFT claim for each plan date up to
// its end and the sheet's today that has none yet, by the claim form's rules (a refused date is tried
// again next time). How many were made shows once done, and goes while the next generate runs.
function GeneratePlans({ sheetId, user }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const generate = useSingleFlightMutation({
    mutationFn: () =>
      postJson<GenerateResult>(`/api/sheets/${encodeURIComponent(sheetId)}/plans/generate`, { user }),
    // Not awaited: the count shows as soon as the generate answers.
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });

  return (
    <section data-testid="plans-panel">
      <h2>Plans</h2>
      <button
        type="button"
        data-testid="plan-generate"
        disabled={generate.isPending}
        onClick={() => {
          generate.reset();
          generate.mutate();
        }}
      >
        Generate plan claims
      </button>{' '}
      Made: <span data-testid="plan-generated-count">{generate.isSuccess ? generate.data.made : ''}</span>
      {generate.isError && (
        <p role="alert" data-testid="plan-generate-error">
          The plans' claims could not be generated.
        </p>
      )}
    </section>
  );
}

export const contributions = [
  PersonHead.fill({ order: 56, Component: PlansHead }),
  PersonCells.fill({ order: 56, Component: PersonPlans }),
  SheetBody.fill({ order: 13.5, Component: GeneratePlans }),
];
