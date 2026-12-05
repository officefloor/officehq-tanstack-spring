import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet, sheetKey } from '../sheet/sheetQuery';
import { bulkRedate } from './claimsQuery';
import { clearSelectedClaims, useSelectedClaims } from './claimSelection';

// "Re-date selected": re-dates every ticked claim to the chosen date, in list order, by the rules of
// re-dating one claim, and shows how many were re-dated and how many were refused. The counts are
// cleared while a new press runs.
function BulkRedate() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const queryClient = useQueryClient();
  const selected = useSelectedClaims();
  const [date, setDate] = useState('');
  const [result, setResult] = useState<{ redated: number; refused: number } | null>(null);
  const [error, setError] = useState('');
  useEffect(() => {
    setDate('');
    setResult(null);
    setError('');
  }, [sheetId]);

  const run = useSingleMutation({
    mutationFn: ({ ids, date }: { ids: number[]; date: string }) => bulkRedate(sheetId, ids, date, user),
    onSuccess: async (r) => {
      // Re-dating claims changes their rows, dues and totals: re-read the sheet's data.
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
      clearSelectedClaims();
      setResult(r);
    },
    onError: () => setError('The selected claims could not be re-dated.'),
  });

  if (!user || !sheet.data) return null;

  return (
    <section data-testid="bulk-redate-panel">
      <input
        type="date"
        data-testid="bulk-redate-date"
        aria-label="Re-date selected to"
        value={date}
        onChange={(e) => {
          setDate(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="bulk-redate"
        disabled={run.isPending}
        onClick={() => {
          setResult(null);
          setError('');
          const d = date.trim();
          if (!/^\d{4}-\d{2}-\d{2}$/.test(d)) {
            setError('Choose the new date for the claims.');
            return;
          }
          run.mutate({ ids: [...selected], date: d });
        }}
      >
        Re-date selected ({selected.size})
      </button>{' '}
      {result && (
        <>
          Re-dated <span data-testid="bulk-redated">{result.redated}</span>, refused{' '}
          <span data-testid="bulk-redate-refused">{result.refused}</span>
        </>
      )}
      {error && (
        <span data-testid="bulk-redate-error" role="alert">
          {error}
        </span>
      )}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 17.5, Component: BulkRedate });
