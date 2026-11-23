import { useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { AS_OF, currentAsOf, setCurrentAsOf } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { asString, useSearchParam } from '../../url/useSearchParam';

/**
 * This screen's as-of date: while one is set, every panel shows the sheet as it stood at the end of
 * that date (the date standing in for the sheet's today) and every change is refused. The date is
 * sent with every request (api/http.ts) and kept in the URL; it belongs to this screen only.
 */
function AsOfPanel({ sheetId }: { sheetId: string; user: string }) {
  const [asOf, setAsOf] = useSearchParam(AS_OF, asString);
  const [typed, setTyped] = useState('');
  const [error, setError] = useState('');
  const queryClient = useQueryClient();

  // The URL is where the date lives; requests read it from the http module, kept in step here.
  if (currentAsOf() !== asOf) setCurrentAsOf(asOf);

  const apply = async (date: string) => {
    setCurrentAsOf(date);
    setAsOf(date === '' ? undefined : date);
    // Everything on the sheet is re-read as of the new date (or as it is now).
    await queryClient.resetQueries({ queryKey: ['sheet', sheetId] });
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const date = typed.trim();
    if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) {
      setError('Enter a date (yyyy-mm-dd).');
      return;
    }
    void apply(date);
  };

  return (
    <section data-testid="asof-panel">
      <p>
        As of: <strong data-testid="sheet-asof">{asOf}</strong>
      </p>
      <form onSubmit={submit}>
        <label>
          Show as of{' '}
          <input
            type="date"
            data-testid="asof-date"
            value={typed}
            onChange={(e) => {
              setTyped(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="asof-set">
          Set
        </button>{' '}
        <button
          type="button"
          data-testid="asof-clear"
          onClick={() => {
            setError('');
            void apply('');
          }}
        >
          Clear
        </button>
      </form>
      {error && (
        <p role="alert" data-testid="asof-error">
          {error}
        </p>
      )}
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 1, Component: AsOfPanel });
