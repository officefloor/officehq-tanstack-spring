import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { setRequestAsOf } from '../../api/http';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { useSheetParam } from './session';

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

/** The screen's as-of date: '' when none. It belongs to this screen (the URL), not the sheet. */
export const useAsOfParam = () => useSearchParam('asof', asString);

/** Start every request off with the as-of date the screen opened with (its URL); from then on the
 *  as-of control keeps them in step as it sets and clears it. Call before any request is made. */
export function useAsOfRequests(): void {
  const [asOf] = useAsOfParam();
  useState(() => setRequestAsOf(asOf));
}

/** Set or clear the as-of date: while one is set, everything on the screen is shown as the sheet
 *  stood at the end of that date (the server answers so), and every change is refused. */
export function AsOf() {
  const [asOf, setAsOf] = useAsOfParam();
  const [sheet] = useSheetParam();
  const [input, setInput] = useState('');
  const client = useQueryClient();
  const apply = (date: string) => {
    setRequestAsOf(date);
    setAsOf(date === '' ? undefined : date);
    // re-load the sheet, which re-reads everything kept under it
    void client.resetQueries({ queryKey: ['sheet', sheet], exact: true });
  };
  return (
    <form
      data-testid="asof-form"
      onSubmit={(e) => {
        e.preventDefault();
        const date = input.trim();
        if (ISO_DATE.test(date)) apply(date);
      }}
    >
      As of: <strong data-testid="sheet-asof">{asOf}</strong>{' '}
      <label>
        View as of{' '}
        <input
          data-testid="asof-date"
          placeholder="YYYY-MM-DD"
          value={input}
          onChange={(e) => setInput(e.target.value)}
        />
      </label>{' '}
      <button type="submit" data-testid="asof-set">
        Set
      </button>{' '}
      <button type="button" data-testid="asof-clear" onClick={() => apply('')}>
        Clear
      </button>
    </form>
  );
}
