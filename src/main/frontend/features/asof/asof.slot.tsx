import { useState } from 'react';
import type { FormEvent } from 'react';
import { useNavigate } from '@tanstack/react-router';
import { useQueryClient } from '@tanstack/react-query';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { asString, useSearchParam } from '../../url/useSearchParam';

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

function validDate(s: string): boolean {
  if (!ISO_DATE.test(s)) return false;
  const [y, m, d] = s.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d));
  return dt.getUTCFullYear() === y && dt.getUTCMonth() === m - 1 && dt.getUTCDate() === d;
}

/**
 * The as-of date of this screen: while set, every read of the sheet is answered as the sheet stood
 * at the end of that date (api/http sends it with every request), and every change is refused. It
 * lives in the URL (`asof`), so it belongs to this screen only.
 */
function AsOf() {
  const [asOf] = useSearchParam('asof', asString);
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [input, setInput] = useState('');
  const [error, setError] = useState('');

  const apply = async (value: string | undefined) => {
    await navigate({
      to: '.',
      search: (prev: Record<string, unknown>) => {
        const next = { ...prev };
        if (value) next.asof = value;
        else delete next.asof;
        return next;
      },
      replace: true,
    });
    // Every read on the screen is answered anew, as of the date now set (or as the sheet stands).
    await queryClient.resetQueries();
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const date = input.trim();
    if (!validDate(date)) {
      setError('Type a date as YYYY-MM-DD.');
      return;
    }
    void apply(date);
  };

  const clear = () => {
    setError('');
    void apply(undefined);
  };

  return (
    <form onSubmit={submit} data-testid="asof-form">
      As of: <strong data-testid="sheet-asof">{asOf}</strong>{' '}
      <input
        data-testid="asof-date"
        placeholder="YYYY-MM-DD"
        value={input}
        onChange={(e) => {
          setInput(e.target.value);
          setError('');
        }}
      />{' '}
      <button type="submit" data-testid="asof-set">
        Show as of
      </button>{' '}
      <button type="button" data-testid="asof-clear" onClick={clear}>
        Clear
      </button>
      {error && (
        <p role="alert" data-testid="asof-error">
          {error}
        </p>
      )}
    </form>
  );
}

export const contribution = SheetPanels.fill({ order: -20, Component: AsOf });
