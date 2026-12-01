import { useState } from 'react';
import { FISCAL_YEAR, useRollover, useRolloverUndo } from './periods';
import { Fig } from '../locale/Fig';

/** The year-end rollover: a fiscal year entry and a button, with how many periods the last rollover made. */
export function Rollover({ sheet }: { sheet: string }) {
  const rollover = useRollover(sheet);
  const undo = useRolloverUndo(sheet);
  const [year, setYear] = useState('');
  const [invalid, setInvalid] = useState(false);
  const made = rollover.isSuccess ? String(rollover.data.made) : '';
  return (
    <form
      data-testid="rollover-form"
      onSubmit={(e) => {
        e.preventDefault();
        setInvalid(false);
        rollover.reset();
        undo.reset();
        const y = year.trim();
        if (!FISCAL_YEAR.test(y)) {
          setInvalid(true);
          return;
        }
        rollover.mutate(y);
      }}
    >
      <label>
        Roll over fiscal year FY{' '}
        <input
          data-testid="rollover-year"
          placeholder="YYYY"
          size={6}
          value={year}
          onChange={(e) => {
            setYear(e.target.value);
            setInvalid(false);
            rollover.reset();
            undo.reset();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="rollover" disabled={rollover.isPending}>
        Roll year over
      </button>{' '}
      Made: <span data-testid="rollover-made"><Fig>{made}</Fig></span>{' '}
      <button
        type="button"
        data-testid="rollover-undo"
        disabled={undo.isPending || rollover.isPending}
        onClick={() => {
          setInvalid(false);
          rollover.reset();
          undo.reset();
          undo.mutate();
        }}
      >
        Undo last rollover
      </button>
      {(invalid || rollover.isError || undo.isError) && (
        <p data-testid="rollover-error">
          {invalid
            ? 'Rolling a year over needs its year (YYYY).'
            : undo.isError
              ? 'Could not undo the rollover: only the steward who made it may, on the same day, while no claim belongs to a period it made.'
              : 'Could not roll the year over: only a steward may, and the year must have periods.'}
        </p>
      )}
    </form>
  );
}
