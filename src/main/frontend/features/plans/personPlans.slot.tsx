import { useState } from 'react';
import { PersonRow } from '../../slots/defs/personRow';
import { useRowAction } from '../people/rowAction';
import { AMOUNT, DATE } from '../claims/claims';
import { type Plan, useAddPlan, useChangePlanAmount, usePausePlan, usePlans } from './plans';
import { Fig } from '../locale/Fig';

const EVERY = /^\d+$/;

/** One plan: its amount, dates, how many claims it has made, its next dates, whether it is paused, and
 *  the buttons that pause and resume it. */
function PlanRow({ sheet, plan: p }: { sheet: string; plan: Plan }) {
  const pause = usePausePlan(sheet, p.id);
  const change = useChangePlanAmount(sheet, p.id);
  const [amount, setAmount] = useState('');
  const [badAmount, setBadAmount] = useState(false);
  const clear = () => {
    pause.reset();
    change.reset();
    setBadAmount(false);
  };
  const acted = useRowAction(p.personId, clear);
  const press = (on: boolean) => {
    acted();
    pause.mutate(on);
  };
  const save = () => {
    acted();
    const a = amount.trim();
    if (!AMOUNT.test(a) || a === '') {
      setBadAmount(true);
      return;
    }
    change.mutate(a, { onSuccess: () => setAmount('') });
  };
  return (
    <li data-testid={`plan-row-${p.id}`}>
      <span data-testid="plan-amount-shown"><Fig>{p.amount}</Fig></span>{' '}
      {p.day != null ? (
        <>
          monthly on day <span data-testid="plan-day"><Fig>{p.day}</Fig></span> from{' '}
        </>
      ) : (
        <>
          every <span data-testid="plan-every"><Fig>{p.every}</Fig></span> days from{' '}
        </>
      )}
      <span data-testid="plan-start">{p.start}</span> to <span data-testid="plan-end">{p.end}</span>
      {p.sheet && (
        <>
          {' '}on sheet <span data-testid="plan-sheet">{p.sheet}</span>
        </>
      )}
      , made{' '}
      <span data-testid="plan-generated"><Fig>{p.generated}</Fig></span>; next{' '}
      <span data-testid="plan-next-dates">{p.nextDates.join(', ')}</span>; paused{' '}
      <span data-testid="plan-paused">{p.paused ? 'yes' : 'no'}</span>{' '}
      <button type="button" data-testid="plan-pause" disabled={pause.isPending} onClick={() => press(true)}>
        Pause
      </button>{' '}
      <button type="button" data-testid="plan-resume" disabled={pause.isPending} onClick={() => press(false)}>
        Resume
      </button>{' '}
      <input
        data-testid="plan-amount"
        placeholder="New amount"
        size={7}
        value={amount}
        onChange={(e) => {
          setAmount(e.target.value);
          clear();
        }}
      />{' '}
      <button type="button" data-testid="plan-amount-save" disabled={change.isPending} onClick={save}>
        Change amount
      </button>
      <ul>
        {(p.changes ?? []).map((c, i) => (
          <li key={i} data-testid="plan-change-line">
            {c.on} amount={c.amount}
          </li>
        ))}
      </ul>
      {(pause.isError || change.isError || badAmount) && (
        <p data-testid="plan-error">
          {badAmount
            ? 'A plan amount is 0.00 or more with up to two decimals.'
            : change.isError
              ? 'Could not change the plan amount.'
              : pause.variables
                ? 'Could not pause the plan: it is already paused.'
                : 'Could not resume the plan: it is not paused.'}
        </p>
      )}
    </li>
  );
}

/** A person's plans (each with how many claims it has made so far) and the form that adds one. */
function PersonPlans({ sheet, personId }: { sheet: string; personId: number }) {
  const plans = usePlans(sheet);
  const add = useAddPlan(sheet, personId);
  const [amount, setAmount] = useState('');
  const [start, setStart] = useState('');
  const [every, setEvery] = useState('');
  const [day, setDay] = useState('');
  const [end, setEnd] = useState('');
  const [target, setTarget] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    add.reset();
  };
  const acted = useRowAction(personId, changed);
  const mine = (plans.data ?? []).filter((p) => p.personId === personId);
  const field = (testid: string, value: string, set: (v: string) => void, placeholder: string, size: number) => (
    <input
      data-testid={testid}
      placeholder={placeholder}
      size={size}
      value={value}
      onChange={(e) => {
        set(e.target.value);
        changed();
      }}
    />
  );
  return (
    <td>
      Plans
      <ul>
        {mine.map((p) => (
          <PlanRow key={p.id} sheet={sheet} plan={p} />
        ))}
      </ul>
      <form
        data-testid="plan-form"
        onSubmit={(e) => {
          e.preventDefault();
          acted();
          const f = { amount: amount.trim(), start: start.trim(), every: every.trim(), day: day.trim(), end: end.trim(), sheet: target.trim() };
          const monthly = f.day !== '';
          if (
            !AMOUNT.test(f.amount) ||
            (monthly
              ? f.every !== '' || !EVERY.test(f.day) || Number(f.day) < 1 || Number(f.day) > 31
              : !EVERY.test(f.every) || Number(f.every) < 1) ||
            !DATE.test(f.start) ||
            f.end === '' ||
            !DATE.test(f.end) ||
            (f.start !== '' && f.end < f.start)
          ) {
            setInvalid(true);
            return;
          }
          add.mutate(f, {
            onSuccess: () => {
              setAmount('');
              setStart('');
              setEvery('');
              setDay('');
              setEnd('');
              setTarget('');
            },
          });
        }}
      >
        {field('plan-form-amount', amount, setAmount, 'Amount', 7)}{' '}
        {field('plan-form-start', start, setStart, 'Start YYYY-MM-DD (today)', 12)}{' '}
        {field('plan-form-every', every, setEvery, 'Every N days', 5)}{' '}
        {field('plan-form-day', day, setDay, 'or monthly on day 1-31', 5)}{' '}
        {field('plan-form-end', end, setEnd, 'End YYYY-MM-DD', 12)}{' '}
        {field('plan-form-sheet', target, setTarget, 'On descendant sheet (this one)', 14)}{' '}
        <button type="submit" data-testid="plan-form-submit" disabled={add.isPending}>
          Add plan
        </button>
        {(invalid || add.isError) && (
          <p data-testid="plan-error">
            {invalid
              ? 'A plan needs an amount of 0.00 or more with up to two decimals, either every 1 or more whole days or monthly on a day from 1 to 31, and an end (YYYY-MM-DD) not before its start.'
              : 'Could not add the plan (a sheet it names must be a descendant of this one).'}
          </p>
        )}
      </form>
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 60, Component: PersonPlans });
