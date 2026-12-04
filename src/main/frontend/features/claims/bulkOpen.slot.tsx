import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet, sheetKey } from '../sheet/sheetQuery';
import { bulkOpen } from './claimsQuery';
import { clearSelectedClaims, useSelectedClaims } from './claimSelection';

// "Open selected": opens every ticked claim that can be opened, in list order, and shows how many
// opened and how many were refused. The counts are cleared while a new press runs.
function BulkOpen() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const queryClient = useQueryClient();
  const selected = useSelectedClaims();
  const [result, setResult] = useState<{ opened: number; refused: number } | null>(null);
  const [error, setError] = useState('');
  // A selection belongs to the sheet it was made on.
  useEffect(() => {
    clearSelectedClaims();
    setResult(null);
  }, [sheetId]);

  const run = useSingleMutation({
    mutationFn: (ids: number[]) => bulkOpen(sheetId, ids, user),
    onSuccess: async (r) => {
      // Opening changes claims, numbers and every total: re-read the sheet's data.
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
      clearSelectedClaims();
      setResult(r);
    },
    onError: () => setError('The selected claims could not be opened.'),
  });

  if (!user || !sheet.data) return null;

  return (
    <section data-testid="bulk-open-panel">
      <button
        type="button"
        data-testid="bulk-open"
        disabled={run.isPending}
        onClick={() => {
          setResult(null);
          setError('');
          run.mutate([...selected]);
        }}
      >
        Open selected ({selected.size})
      </button>{' '}
      {result && (
        <>
          Opened <span data-testid="bulk-opened">{result.opened}</span>, refused{' '}
          <span data-testid="bulk-refused">{result.refused}</span>
        </>
      )}
      {error && (
        <span data-testid="bulk-open-error" role="alert">
          {error}
        </span>
      )}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 15, Component: BulkOpen });
