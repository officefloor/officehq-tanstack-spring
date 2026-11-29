import { useState } from 'react';
import { GRADES } from '../people/people';
import { PCT, useSetRate } from './rates';

/** The form to set a grade's rate. */
export function RateForm({ sheet }: { sheet: string }) {
  const save = useSetRate(sheet);
  const [grade, setGrade] = useState<string>(GRADES[0]);
  const [pct, setPct] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    save.reset();
  };
  return (
    <form
      data-testid="rate-form"
      onSubmit={(e) => {
        e.preventDefault();
        changed();
        const value = pct.trim();
        if (!PCT.test(value)) {
          setInvalid(true);
          return;
        }
        save.mutate({ grade, pct: value }, { onSuccess: () => setPct('') });
      }}
    >
      <label>
        Grade{' '}
        <select
          data-testid="rate-form-grade"
          value={grade}
          onChange={(e) => {
            setGrade(e.target.value);
            changed();
          }}
        >
          {GRADES.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>
      </label>{' '}
      <label>
        Rate %{' '}
        <input
          data-testid="rate-form-pct"
          placeholder="0.00"
          size={8}
          value={pct}
          onChange={(e) => {
            setPct(e.target.value);
            changed();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="rate-form-submit" disabled={save.isPending}>
        Set rate
      </button>
      {(invalid || save.isError) && (
        <p data-testid="rate-form-error">
          {invalid ? 'A rate is a percent of 0.00 or more, with up to two decimals.' : 'Could not set the rate.'}
        </p>
      )}
    </form>
  );
}
