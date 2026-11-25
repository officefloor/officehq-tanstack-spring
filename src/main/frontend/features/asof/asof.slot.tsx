import { useState } from 'react';
import { useNavigate } from '@tanstack/react-router';
import { useQueryClient } from '@tanstack/react-query';
import { AS_OF_PARAM } from '../../api/asOf';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { SheetBody } from '../../slots/defs/sheetBody';

/**
 * This screen's as-of date: set, it shows the whole sheet as it stood at the end of that date (the
 * date standing in for the sheet's today), and every change is refused until it is cleared. It is
 * this user's screen only: it lives in the URL, and the requests from this screen carry it.
 */
function AsOf() {
  const [asOf] = useSearchParam(AS_OF_PARAM, asString);
  const [date, setDate] = useState('');
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const apply = async (value: string) => {
    await navigate({
      to: '.',
      search: (prev: Record<string, unknown>) => {
        const next = { ...prev };
        if (value) next[AS_OF_PARAM] = value;
        else delete next[AS_OF_PARAM];
        return next;
      },
      replace: true,
    });
    // Everything on screen is read again, as of the new date (or as it stands now).
    await queryClient.resetQueries();
  };

  return (
    <form
      data-testid="asof-form"
      onSubmit={(e) => {
        e.preventDefault();
        if (date.trim()) void apply(date.trim());
      }}
    >
      As of: <strong data-testid="sheet-asof">{asOf}</strong>{' '}
      <input type="date" data-testid="asof-date" value={date} onChange={(e) => setDate(e.target.value)} />{' '}
      <button type="submit" data-testid="asof-set">
        Show as of
      </button>{' '}
      <button type="button" data-testid="asof-clear" onClick={() => void apply('')}>
        Clear as of
      </button>
    </form>
  );
}

export const contribution = SheetBody.fill({ order: 1, Component: AsOf });
