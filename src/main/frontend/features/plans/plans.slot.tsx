import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PeopleTools, PersonCells, PersonColumns } from '../../slots/defs/personRow';
import type { Person } from '../people/people';
import { sheetKey } from '../session/session';
import { generatePath, personPlansPath, planAmountPath, planPausePath, plansKey, usePlans } from './plans';
import type { Plan } from './plans';

const DATE = /^\d{4}-\d{2}-\d{2}$/;
const AMOUNT = /^\d+(\.\d{1,2})?$/;
const WHOLE = /^\d+$/;

type PlanBody = {
  amount: string;
  start: string;
  every: number | null;
  day: number | null;
  end: string;
  sheet: string | null;
};

/** A person's plans (each with how many claims it has made) and the form that adds one. */
function PlanCell({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const queryClient = useQueryClient();
  const plans = usePlans(sheet);
  const [amount, setAmount] = useState('');
  const [start, setStart] = useState('');
  const [every, setEvery] = useState('');
  const [day, setDay] = useState('');
  const [end, setEnd] = useState('');
  const [target, setTarget] = useState('');
  const [error, setError] = useState('');
  const once = useSubmitOnce();

  const mine = (plans.data ?? []).filter((p) => p.personId === person.id);

  const add = useMutation({
    onSettled: once.release,
    mutationFn: (body: PlanBody) => postJson<unknown>(personPlansPath(sheet, person.id), { user, ...body }),
    onSuccess: async () => {
      setAmount('');
      setStart('');
      setEvery('');
      setDay('');
      setEnd('');
      setTarget('');
      await queryClient.invalidateQueries({ queryKey: plansKey(sheet) });
    },
    onError: () => setError('This plan could not be added.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const a = amount.trim();
    const s = start.trim();
    const n = every.trim();
    const m = day.trim();
    const t = end.trim();
    const g = target.trim();
    if (!AMOUNT.test(a)) {
      setError('Type an amount of 0.00 or more, with at most two decimals.');
      return;
    }
    if (!DATE.test(s) || !DATE.test(t)) {
      setError('Type the start and end as YYYY-MM-DD.');
      return;
    }
    if ((n === '') === (m === '')) {
      setError('Type either an interval in days or a day of the month.');
      return;
    }
    if (n !== '' && (!WHOLE.test(n) || Number(n) < 1)) {
      setError('Type the interval as a whole number of days, at least 1.');
      return;
    }
    if (m !== '' && (!WHOLE.test(m) || Number(m) < 1 || Number(m) > 31)) {
      setError('Type the day of the month as a whole number from 1 to 31.');
      return;
    }
    if (t < s) {
      setError('The end may not be before the start.');
      return;
    }
    if (!once.take()) return;
    add.mutate({ amount: a, start: s, every: n === '' ? null : Number(n), day: m === '' ? null : Number(m), end: t, sheet: g === '' ? null : g });
  };

  const edit = (set: (v: string) => void) => (e: { target: { value: string } }) => {
    set(e.target.value);
    setError('');
  };

  return (
    <td>
      <ul>
        {mine.map((p) => (
          <li key={p.id} data-testid={`plan-row-${p.id}`}>
            <span data-testid="plan-amount-shown">{p.amount}</span>{' '}
            {p.day !== null ? (
              <>
                monthly on day <span data-testid="plan-day">{p.day}</span>
              </>
            ) : (
              <>
                every <span data-testid="plan-every">{p.every}</span> days
              </>
            )}{' '}
            from <span data-testid="plan-start">{p.start}</span> to <span data-testid="plan-end">{p.end}</span>; made{' '}
            <span data-testid="plan-generated">{p.generated}</span>; next{' '}
            <span data-testid="plan-next-dates">{p.nextDates}</span>
            {p.sheet !== null && (
              <>
                ; on sheet <span data-testid="plan-sheet">{p.sheet}</span>
              </>
            )}
            <PlanActions user={user} sheet={sheet} plan={p} />
          </li>
        ))}
      </ul>
      <form onSubmit={submit}>
        <input data-testid="plan-form-amount" placeholder="Amount" value={amount} onChange={edit(setAmount)} />{' '}
        <input data-testid="plan-form-start" placeholder="Start YYYY-MM-DD" value={start} onChange={edit(setStart)} />{' '}
        <input data-testid="plan-form-every" placeholder="Every N days" value={every} onChange={edit(setEvery)} />{' '}
        <input data-testid="plan-form-day" placeholder="or day of month" value={day} onChange={edit(setDay)} />{' '}
        <input data-testid="plan-form-end" placeholder="End YYYY-MM-DD" value={end} onChange={edit(setEnd)} />{' '}
        <input data-testid="plan-form-sheet" placeholder="On sheet (optional)" value={target} onChange={edit(setTarget)} />{' '}
        <button type="submit" data-testid="plan-form-submit" disabled={add.isPending}>
          Add plan
        </button>
      </form>
      {error && (
        <p role="alert" data-testid="plan-error">
          {error}
        </p>
      )}
    </td>
  );
}

/** A plan's actions (pause, resume, change amount) with the one error they share: any action on
 *  the plan clears the error the one before left. */
function PlanActions({ user, sheet, plan }: { user: string; sheet: string; plan: Plan }) {
  const [error, setError] = useState('');
  return (
    <>
      <PlanPause user={user} sheet={sheet} plan={plan} setError={setError} />
      <PlanAmount user={user} sheet={sheet} plan={plan} setError={setError} />
      {error && (
        <span role="alert" data-testid="plan-error">
          {' '}
          {error}
        </span>
      )}
    </>
  );
}

type ActionProps = { user: string; sheet: string; plan: Plan; setError: (e: string) => void };

/** Whether the plan is paused, with the buttons that pause and resume it. */
function PlanPause({ user, sheet, plan, setError }: ActionProps) {
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const toggle = useMutation({
    onSettled: once.release,
    mutationFn: (on: boolean) => postJson<unknown>(planPausePath(sheet, plan.id, on), { user }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: plansKey(sheet) });
    },
    onError: (_e, on) => setError(on ? 'This plan could not be paused.' : 'This plan could not be resumed.'),
  });

  const press = (on: boolean) => () => {
    setError('');
    if (!once.take()) return;
    toggle.mutate(on);
  };

  return (
    <>
      ; paused <span data-testid="plan-paused">{plan.paused ? 'yes' : 'no'}</span>{' '}
      <button type="button" data-testid="plan-pause" disabled={toggle.isPending} onClick={press(true)}>
        Pause
      </button>{' '}
      <button type="button" data-testid="plan-resume" disabled={toggle.isPending} onClick={press(false)}>
        Resume
      </button>
    </>
  );
}

/** The plan's amount changes, oldest first, and the entry that changes its amount from today on. */
function PlanAmount({ user, sheet, plan, setError }: ActionProps) {
  const queryClient = useQueryClient();
  const [amount, setAmount] = useState('');
  const once = useSubmitOnce();

  const change = useMutation({
    onSettled: once.release,
    mutationFn: (a: string) => postJson<unknown>(planAmountPath(sheet, plan.id), { user, amount: a }),
    onSuccess: async () => {
      setAmount('');
      // the plan's DRAFT claims take the new amount: claim lists and totals move across the sheet
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheet) });
    },
    onError: () => setError("This plan's amount could not be changed."),
  });

  const save = () => {
    setError('');
    const a = amount.trim();
    if (!AMOUNT.test(a)) {
      setError('Type an amount of 0.00 or more, with at most two decimals.');
      return;
    }
    if (!once.take()) return;
    change.mutate(a);
  };

  return (
    <>
      <ul>
        {plan.changes.map((line, i) => (
          <li key={i} data-testid="plan-change-line">
            {line}
          </li>
        ))}
      </ul>
      <input
        data-testid="plan-amount"
        placeholder="New amount"
        value={amount}
        onChange={(e) => {
          setAmount(e.target.value);
          setError('');
        }}
      />{' '}
      <button type="button" data-testid="plan-amount-save" disabled={change.isPending} onClick={save}>
        Change amount
      </button>
    </>
  );
}

/** Makes the plans' DRAFT claims that are due and not made yet, and shows how many were made. */
function GeneratePlans({ user, sheet }: { user: string; sheet: string }) {
  const queryClient = useQueryClient();
  const [made, setMade] = useState<number | null>(null);
  const [error, setError] = useState('');
  const once = useSubmitOnce();

  useEffect(() => {
    setMade(null);
    setError('');
  }, [sheet]);

  const generate = useMutation({
    onSettled: once.release,
    mutationFn: () => postJson<{ made: number }>(generatePath(sheet), { user }),
    onSuccess: async (r) => {
      // new claims move lists, counts and summaries across the sheet
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheet) });
      setMade(r.made);
    },
    onError: () => setError("The plans' claims could not be generated."),
  });

  const press = () => {
    setMade(null);
    setError('');
    if (!once.take()) return;
    generate.mutate();
  };

  return (
    <div>
      <button type="button" data-testid="plan-generate" disabled={generate.isPending} onClick={press}>
        Generate plan claims
      </button>
      {made !== null && (
        <>
          {' '}
          Made <span data-testid="plan-generated-count">{made}</span>
        </>
      )}
      {error && (
        <p role="alert" data-testid="plan-generate-error">
          {error}
        </p>
      )}
    </div>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 25, Component: () => <th>Plans</th> }),
  PersonCells.fill({ order: 25, Component: PlanCell }),
  PeopleTools.fill({ order: 26, Component: GeneratePlans }),
];
