import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { SheetView } from '../../slots/defs/sheetView';
import { usePersonRowAction } from '../people/usePersonRowAction';
import { useAddPlan, useChangePlanAmount, useGeneratePlans, usePausePlan, usePlans, type Plan } from './usePlans';
import { Fig } from '../locale/Fig';

/**
 * A plan's paused yes/no and its pause and resume buttons. A refused press (pausing a paused plan,
 * resuming a running one) shows the plan's error, which the next action on the person's row clears.
 */
function PlanPauseControls({ sheetId, plan }: { sheetId: string; plan: Plan }) {
  const pause = usePausePlan(sheetId, plan.id);
  const pauseOnce = useSubmitOnce(pause);
  const touchRow = usePersonRowAction(sheetId, plan.personId, pause.reset);
  const press = (on: boolean) => () => {
    touchRow();
    pauseOnce(on);
  };
  return (
    <>
      ; paused <span data-testid="plan-paused">{plan.paused ? 'yes' : 'no'}</span>{' '}
      <button type="button" data-testid="plan-pause" disabled={pause.isPending} onClick={press(true)}>
        Pause
      </button>{' '}
      <button type="button" data-testid="plan-resume" disabled={pause.isPending} onClick={press(false)}>
        Resume
      </button>
      {pause.isError && (
        <p role="alert" data-testid="plan-error">
          A paused plan cannot be paused again, and only a paused plan can be resumed.
        </p>
      )}
    </>
  );
}

/**
 * A plan's amount entry and save button, and its changes, oldest first, each as <date> amount=<amount>.
 * A refused save (a bad amount) shows the plan's error, which the next change to the entry or the
 * next action on the person's row clears.
 */
function PlanAmountControls({ sheetId, plan }: { sheetId: string; plan: Plan }) {
  const change = useChangePlanAmount(sheetId, plan.id);
  const changeOnce = useSubmitOnce(change);
  const touchRow = usePersonRowAction(sheetId, plan.personId, change.reset);
  const [amount, setAmount] = useState('');
  const save = () => {
    touchRow();
    changeOnce(amount, { onSuccess: () => setAmount('') });
  };
  return (
    <>
      {' '}
      <input
        data-testid="plan-amount"
        placeholder="new amount"
        value={amount}
        onChange={(e) => {
          setAmount(e.target.value);
          change.reset();
        }}
      />{' '}
      <button type="button" data-testid="plan-amount-save" disabled={change.isPending} onClick={save}>
        Save amount
      </button>
      {change.isError && (
        <p role="alert" data-testid="plan-error">
          Enter an amount with up to two decimals, 0.00 or more.
        </p>
      )}
      <ul data-testid="plan-changes">
        {plan.changes.map((c, i) => (
          <li key={i} data-testid="plan-change-line">
            {c.date} amount={c.amount}
          </li>
        ))}
      </ul>
    </>
  );
}

function PlansHead() {
  return <th>Plans</th>;
}

/**
 * The person's plans (each its amount, start, every N days or monthly day, end, how many claims it has made so
 * far and its next five plan dates after the sheet's today) and the form that adds one. A refused addition shows the row's plan error, which the next
 * change to the form or the next action on the row clears.
 */
function PersonPlans({ sheetId, personId }: { sheetId: string; personId: number }) {
  const plans = (usePlans(sheetId).data ?? []).filter((p) => p.personId === personId);
  const add = useAddPlan(sheetId, personId);
  const addOnce = useSubmitOnce(add);
  const touchRow = usePersonRowAction(sheetId, personId, add.reset);
  const [amount, setAmount] = useState('');
  const [start, setStart] = useState('');
  const [every, setEvery] = useState('');
  const [day, setDay] = useState('');
  const [end, setEnd] = useState('');
  const [target, setTarget] = useState('');

  const field = (set: (v: string) => void) => (e: { target: { value: string } }) => {
    set(e.target.value);
    add.reset();
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    touchRow();
    addOnce({ amount, start, every, day, end, sheet: target }, {
      onSuccess: () => {
        setAmount('');
        setStart('');
        setEvery('');
        setDay('');
        setEnd('');
        setTarget('');
      },
    });
  };

  return (
    <td data-testid="person-plans">
      <ul data-testid="plan-list">
        {plans.map((p) => (
          <li key={p.id} data-testid={`plan-row-${p.id}`}>
            <span data-testid="plan-amount-shown"><Fig v={p.amount} /></span> from{' '}
            <span data-testid="plan-start">{p.start}</span>{' '}
            {p.day != null ? (
              <>
                monthly on day <span data-testid="plan-day">{p.day}</span>
              </>
            ) : (
              <>
                every <span data-testid="plan-every">{p.every}</span> days
              </>
            )}{' '}
            to <span data-testid="plan-end">{p.end}</span>; made{' '}
            <span data-testid="plan-generated">{p.generated}</span>; next{' '}
            <span data-testid="plan-next-dates">{p.nextDates}</span>
            <PlanPauseControls sheetId={sheetId} plan={p} />
            <PlanAmountControls sheetId={sheetId} plan={p} />
          </li>
        ))}
      </ul>
      <form data-testid="plan-form" onSubmit={submit}>
        <input data-testid="plan-form-amount" placeholder="0.00" value={amount} onChange={field(setAmount)} />{' '}
        <input data-testid="plan-form-start" type="date" value={start} onChange={field(setStart)} />{' '}
        <input data-testid="plan-form-every" placeholder="every N days" value={every} onChange={field(setEvery)} />{' '}
        <input data-testid="plan-form-day" placeholder="or day of month" value={day} onChange={field(setDay)} />{' '}
        <input data-testid="plan-form-end" type="date" value={end} onChange={field(setEnd)} />{' '}
        <input
          data-testid="plan-form-sheet"
          placeholder="on descendant sheet (optional)"
          value={target}
          onChange={field(setTarget)}
        />{' '}
        <button type="submit" data-testid="plan-form-submit" disabled={add.isPending}>
          Add plan
        </button>
        {add.isError && (
          <p role="alert" data-testid="plan-error">
            Enter an amount with up to two decimals, a start, either every N days (a whole number, at least 1) or a
            day of the month (1 to 31), an end not before the start, and, if a sheet is named, one of this sheet's
            descendants.
          </p>
        )}
      </form>
    </td>
  );
}

/**
 * The button that makes every plan's due DRAFT claims, and how many the last press made. The count
 * is cleared as soon as the button is pressed again.
 */
function GeneratePlans({ sheetId }: { sheetId: string }) {
  const generate = useGeneratePlans(sheetId);
  const generateOnce = useSubmitOnce(generate);
  return (
    <section data-testid="plan-generate-bar">
      <button type="button" data-testid="plan-generate" disabled={generate.isPending} onClick={() => generateOnce()}>
        Generate plan claims
      </button>
      {generate.isSuccess && (
        <>
          {' '}
          Made <strong data-testid="plan-generated-count">{generate.data.made}</strong>
        </>
      )}
      {generate.isError && (
        <p role="alert" data-testid="plan-generate-error">
          The plans' claims could not be generated.
        </p>
      )}
    </section>
  );
}

export const contributions = [
  PersonHead.fill({ order: 21, Component: PlansHead }),
  PersonRow.fill({ order: 21, Component: PersonPlans }),
  SheetView.fill({ order: 12.5, Component: GeneratePlans }),
];
