import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useNavigate } from '@tanstack/react-router';
import { HomeTop } from '../../slots/defs/homeTop';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { useCurrentUser } from '../session/session';

// The as-of date: while it is set, this user's screen shows the sheet as it stood at the end of that
// date (every figure, flag and list, with the date standing in for the sheet's today), and every
// change is refused. It lives in the URL (`asof`), so it belongs to this screen only; every request
// carries it (api/http.ts), and the server answers accordingly.
function AsOf() {
  const [user] = useCurrentUser();
  const [asOf] = useSearchParam('asof', asString);
  const [input, setInput] = useState('');
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const show = async (date: string) => {
    await navigate({
      to: '.',
      search: (prev: Record<string, unknown>) => {
        const next = { ...prev };
        if (date === '') delete next.asof;
        else next.asof = date;
        return next;
      },
      replace: true,
    });
    // Everything on screen is re-read as of the new date (or as the store holds it now).
    // What is on screen stays until the new answers replace it.
    await queryClient.invalidateQueries();
  };

  if (!user) return <></>;

  return (
    <section data-testid="asof">
      <form
        onSubmit={(e) => {
          e.preventDefault();
          const date = input.trim();
          if (/^\d{4}-\d{2}-\d{2}$/.test(date)) void show(date);
        }}
      >
        <label>
          As of{' '}
          <input data-testid="asof-date" type="date" value={input} onChange={(e) => setInput(e.target.value)} />
        </label>{' '}
        <button type="submit" data-testid="asof-set">
          Show as of
        </button>{' '}
        <button type="button" data-testid="asof-clear" onClick={() => void show('')}>
          Show now
        </button>{' '}
        Showing as of: <strong data-testid="sheet-asof">{asOf}</strong>
      </form>
    </section>
  );
}

export const contribution = HomeTop.fill({ order: 15, Component: AsOf });
