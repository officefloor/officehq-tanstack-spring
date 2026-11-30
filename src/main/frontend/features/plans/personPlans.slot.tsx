import { useState } from 'react';
import { PersonRow } from '../../slots/defs/personRow';
import { useRowAction } from '../people/rowAction';
import { AMOUNT, DATE } from '../claims/claims';
import { useAddPlan, usePlans } from './plans';
import { Fig } from '../locale/Fig';

const EVERY = /^\d+$/;

/** A person's plans (each with how many claims it has made so far) and the form that adds one. */
function PersonPlans({ sheet, personId }: { sheet: string; personId: number }) {
  const plans = usePlans(sheet);
  const add = useAddPlan(sheet, personId);
  const [amount, setAmount] = useState('');
  const [start, setStart] = useState('');
  const [every, setEvery] = useState('');
  const [day, setDay] = useState('');
  const [end, setEnd] = useState('');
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
          <li key={p.id} data-testid={`plan-row-${p.id}`}>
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
            <span data-testid="plan-start">{p.start}</span> to <span data-testid="plan-end">{p.end}</span>, made{' '}
            <span data-testid="plan-generated"><Fig>{p.generated}</Fig></span>; next{' '}
            <span data-testid="plan-next-dates">{p.nextDates.join(', ')}</span>
          </li>
        ))}
      </ul>
      <form
        data-testid="plan-form"
        onSubmit={(e) => {
          e.preventDefault();
          acted();
          const f = { amount: amount.trim(), start: start.trim(), every: every.trim(), day: day.trim(), end: end.trim() };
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
            },
          });
        }}
      >
        {field('plan-form-amount', amount, setAmount, 'Amount', 7)}{' '}
        {field('plan-form-start', start, setStart, 'Start YYYY-MM-DD (today)', 12)}{' '}
        {field('plan-form-every', every, setEvery, 'Every N days', 5)}{' '}
        {field('plan-form-day', day, setDay, 'or monthly on day 1-31', 5)}{' '}
        {field('plan-form-end', end, setEnd, 'End YYYY-MM-DD', 12)}{' '}
        <button type="submit" data-testid="plan-form-submit" disabled={add.isPending}>
          Add plan
        </button>
        {(invalid || add.isError) && (
          <p data-testid="plan-error">
            {invalid
              ? 'A plan needs an amount of 0.00 or more with up to two decimals, either every 1 or more whole days or monthly on a day from 1 to 31, and an end (YYYY-MM-DD) not before its start.'
              : 'Could not add the plan.'}
          </p>
        )}
      </form>
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 60, Component: PersonPlans });
