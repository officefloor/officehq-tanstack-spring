import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { setAsOf, useAsOf } from '../../api/asOf';
import { SheetBody } from '../../slots/defs/sheetBody';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

// This user's screen as of a date. While one is set, everything on the screen shows the sheet as it
// stood at the end of the last day on or before it (the date standing in for the sheet's today), and
// every change is refused. Other users' screens are unaffected. A blank date clears it.
function AsOf(_: { sheetId: string; user: string }) {
  const asOf = useAsOf();
  const [date, setDate] = useState('');
  const [error, setError] = useState(false);
  const queryClient = useQueryClient();

  const apply = async (next: string) => {
    setAsOf(next);
    // Everything on the screen is re-read as of the new date (or as the store holds it now).
    await queryClient.invalidateQueries();
  };

  return (
    <section data-testid="asof-panel">
      <form
        onSubmit={(e) => {
          e.preventDefault();
          const d = date.trim();
          if (d !== '' && (!DATE.test(d) || Number.isNaN(Date.parse(d)))) {
            setError(true);
            return;
          }
          setError(false);
          void apply(d);
        }}
      >
        <p>
          As of: <strong data-testid="sheet-asof">{asOf}</strong>
        </p>
        <label>
          Show as of{' '}
          <input
            type="date"
            data-testid="asof-date"
            value={date}
            onChange={(e) => {
              setDate(e.target.value);
              setError(false);
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="asof-set">
          Set as-of
        </button>{' '}
        <button
          type="button"
          data-testid="asof-clear"
          onClick={() => {
            setError(false);
            setDate('');
            void apply('');
          }}
        >
          Clear as-of
        </button>
      </form>
      {error && (
        <p role="alert" data-testid="asof-error">
          The as-of date must be a date (YYYY-MM-DD).
        </p>
      )}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 1, Component: AsOf });
