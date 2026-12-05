import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet, sheetKey } from '../sheet/sheetQuery';
import { bulkHold } from '../people/peopleQuery';
import { clearRowError } from '../people/rowError';
import { clearSelectedPeople, useSelectedPeople } from '../people/personSelection';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

// "Hold selected": puts a hold on every ticked person from a date (blank for the sheet's today) to a
// date (blank: open-ended), in list order, exactly as each row's hold would, and shows how many were
// held. The count is cleared while a new press runs.
function BulkHold() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const queryClient = useQueryClient();
  const selected = useSelectedPeople();
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [held, setHeld] = useState<number | null>(null);
  const [error, setError] = useState('');
  useEffect(() => {
    setHeld(null);
    setError('');
  }, [sheetId]);

  const run = useSingleMutation({
    mutationFn: (input: { ids: number[]; from: string; to: string }) =>
      bulkHold(sheetId, input.ids, input.from, input.to, user),
    onSuccess: async (r) => {
      // A hold changes pool cuts and totals: re-read the sheet's data.
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
      clearSelectedPeople();
      setFrom('');
      setTo('');
      setHeld(r.held);
    },
    onError: () => setError('The selected people could not be held.'),
  });

  if (!user || !sheet.data) return null;

  return (
    <section data-testid="bulk-hold-panel">
      <label>
        Hold from{' '}
        <input
          data-testid="bulk-hold-from"
          placeholder="from yyyy-mm-dd"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            setError('');
          }}
        />
      </label>{' '}
      <label>
        to{' '}
        <input
          data-testid="bulk-hold-to"
          placeholder="to (open)"
          value={to}
          onChange={(e) => {
            setTo(e.target.value);
            setError('');
          }}
        />
      </label>{' '}
      <button
        type="button"
        data-testid="bulk-hold"
        disabled={run.isPending}
        onClick={() => {
          setHeld(null);
          setError('');
          selected.forEach((id) => clearRowError(id));
          const f = { from: from.trim(), to: to.trim() };
          if ((f.from !== '' && !DATE.test(f.from)) || (f.to !== '' && !DATE.test(f.to))) {
            setError('A hold date is yyyy-mm-dd.');
            return;
          }
          if (f.from !== '' && f.to !== '' && f.to < f.from) {
            setError('A hold cannot end before it starts.');
            return;
          }
          run.mutate({ ids: [...selected], ...f });
        }}
      >
        Hold selected ({selected.size})
      </button>{' '}
      {held !== null && (
        <>
          Held <span data-testid="bulk-held">{held}</span>
        </>
      )}
      {error && (
        <span data-testid="person-error" role="alert">
          {error}
        </span>
      )}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 11.3, Component: BulkHold });
