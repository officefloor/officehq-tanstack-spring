import { useEffect, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { AppHeader } from '../../slots/defs/appHeader';
import { requestAsOf, setRequestAsOf } from '../../api/http';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { useCurrentUser } from '../session/session';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

function isDate(d: string): boolean {
  if (!DATE.test(d)) return false;
  const t = new Date(`${d}T00:00:00Z`);
  return !Number.isNaN(t.getTime()) && t.toISOString().slice(0, 10) === d;
}

// The as-of date of this screen (the `asof` search param): while set, every read of the sheet is
// answered as it stood at the end of that date, and every change is refused by the server. It
// belongs to this screen only — other users are unaffected. Setting or clearing it re-reads everything.
function AsOf() {
  const [user] = useCurrentUser();
  const [asof, setAsof] = useSearchParam('asof', asString);
  const [date, setDate] = useState('');
  const [invalid, setInvalid] = useState(false);
  const queryClient = useQueryClient();
  // the requests follow the URL (a reload of the page keeps the as-of date)
  if (requestAsOf() !== asof) setRequestAsOf(asof);
  const shown = useRef(asof);
  useEffect(() => {
    if (shown.current === asof) return;
    shown.current = asof;
    void queryClient.resetQueries();
  }, [asof, queryClient]);

  if (!user) return null;

  const apply = (d: string) => {
    setRequestAsOf(d);
    setAsof(d);
    if (shown.current !== d) {
      shown.current = d;
      void queryClient.resetQueries();
    }
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const d = date.trim();
    if (!isDate(d)) {
      setInvalid(true);
      return;
    }
    setInvalid(false);
    apply(d);
  };

  return (
    <div data-testid="asof-panel">
      <form onSubmit={submit}>
        <input
          data-testid="asof-date"
          type="text"
          placeholder="As of yyyy-mm-dd"
          value={date}
          onChange={(e) => {
            setDate(e.target.value);
            setInvalid(false);
          }}
        />
        <button type="submit" data-testid="asof-set">
          Show as of
        </button>
        <button
          type="button"
          data-testid="asof-clear"
          onClick={() => {
            setInvalid(false);
            apply('');
          }}
        >
          Show now
        </button>
        {invalid && <span data-testid="asof-error">Enter a date (yyyy-mm-dd).</span>}
      </form>
      <span>
        As of <strong data-testid="sheet-asof">{asof}</strong>
      </span>
    </div>
  );
}

export const contribution = AppHeader.fill({ order: 25, Component: AsOf });
