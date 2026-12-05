import { useEffect, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { setRequestAsOf } from '../../api/http';
import { AppHeader } from '../../slots/defs/appHeader';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { useCurrentUser } from '../session/session';

// The as-of control: show the sheet as it stood at the end of a date. The date belongs to this
// screen only (URL search param `asof`) and travels with every request (see api/http.ts): while it
// is set, every figure on the screen is read as of that date and every change is refused.
function AsOf() {
  const [user] = useCurrentUser();
  const [asOf, setAsOf] = useSearchParam('asof', asString);
  const queryClient = useQueryClient();
  const [input, setInput] = useState('');
  const [error, setError] = useState('');

  // Kept in step with the URL before any query this render starts can run.
  setRequestAsOf(asOf);

  // Once the date changes, everything on screen is re-read as of it (or as the store holds it now).
  const shownAsOf = useRef(asOf);
  useEffect(() => {
    if (shownAsOf.current === asOf) return;
    shownAsOf.current = asOf;
    void queryClient.resetQueries();
  }, [asOf, queryClient]);

  if (!user) return null;

  // Setting or clearing the date drops every cached read at once, before the new date is shown,
  // so nothing taken from the screen afterwards (an export) can still carry the old figures.
  const change = (date: string) => {
    if (date !== shownAsOf.current) {
      shownAsOf.current = date;
      setRequestAsOf(date);
      void queryClient.resetQueries();
    }
    setAsOf(date || undefined);
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const date = input.trim();
    if (!/^\d{4}-\d{2}-\d{2}$/.test(date) || !isRealDate(date)) {
      setError('The as-of date is a date, yyyy-mm-dd.');
      return;
    }
    setError('');
    change(date);
  };

  return (
    <form onSubmit={submit}>
      As of: <strong data-testid="sheet-asof">{asOf}</strong>{' '}
      <input
        type="date"
        data-testid="asof-date"
        aria-label="As-of date"
        value={input}
        onChange={(e) => {
          setInput(e.target.value);
          setError('');
        }}
      />{' '}
      <button type="submit" data-testid="asof-set">
        Show as of
      </button>{' '}
      <button
        type="button"
        data-testid="asof-clear"
        onClick={() => {
          setError('');
          change('');
        }}
      >
        Clear as-of
      </button>
      {error && <span data-testid="asof-error" role="alert">{error}</span>}
    </form>
  );
}

function isRealDate(iso: string): boolean {
  const d = new Date(`${iso}T00:00:00Z`);
  return !Number.isNaN(d.getTime()) && d.toISOString().slice(0, 10) === iso;
}

export const contribution = AppHeader.fill({ order: 15, Component: AsOf });
