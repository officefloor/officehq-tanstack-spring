import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet, sheetKey } from '../sheet/sheetQuery';
import { bulkRetire } from '../people/peopleQuery';
import { clearRowError } from '../people/rowError';
import { clearSelectedPeople, useSelectedPeople } from '../people/personSelection';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

// "Retire selected": retires every ticked person from a date (blank for the sheet's today), in list
// order, exactly as each row's retire would, and shows how many were retired. The count is cleared
// while a new press runs.
function BulkRetire() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const queryClient = useQueryClient();
  const selected = useSelectedPeople();
  const [from, setFrom] = useState('');
  const [retired, setRetired] = useState<number | null>(null);
  const [error, setError] = useState('');
  useEffect(() => {
    setRetired(null);
    setError('');
  }, [sheetId]);

  const run = useSingleMutation({
    mutationFn: (input: { ids: number[]; from: string }) => bulkRetire(sheetId, input.ids, input.from, user),
    onSuccess: async (r) => {
      // A retirement changes dues, pools and every total: re-read the sheet's data.
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
      clearSelectedPeople();
      setFrom('');
      setRetired(r.retired);
    },
    onError: () => setError('The selected people could not be retired.'),
  });

  if (!user || !sheet.data) return null;

  return (
    <section data-testid="bulk-retire-panel">
      <label>
        Retire from{' '}
        <input
          data-testid="bulk-retire-date"
          placeholder="yyyy-mm-dd"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            setError('');
          }}
        />
      </label>{' '}
      <button
        type="button"
        data-testid="bulk-retire"
        disabled={run.isPending}
        onClick={() => {
          setRetired(null);
          setError('');
          selected.forEach((id) => clearRowError(id));
          const date = from.trim();
          if (date !== '' && !DATE.test(date)) {
            setError('A retirement date is yyyy-mm-dd.');
            return;
          }
          run.mutate({ ids: [...selected], from: date });
        }}
      >
        Retire selected ({selected.size})
      </button>{' '}
      {retired !== null && (
        <>
          Retired <span data-testid="bulk-retired">{retired}</span>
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

export const contribution = HomeMain.fill({ order: 11.2, Component: BulkRetire });
