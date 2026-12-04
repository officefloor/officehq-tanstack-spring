import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet, sheetKey } from '../sheet/sheetQuery';
import { usePeople } from '../people/peopleQuery';
import { bulkReassign } from './claimsQuery';
import { clearSelectedClaims, useSelectedClaims } from './claimSelection';

// "Move selected to": moves every ticked claim to the chosen person, in list order, by the rules of
// reassigning one claim, and shows how many moved and how many were refused. The counts are
// cleared while a new press runs.
function BulkReassign() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const people = usePeople(sheetId, user, true);
  const queryClient = useQueryClient();
  const selected = useSelectedClaims();
  const [to, setTo] = useState('');
  const [result, setResult] = useState<{ reassigned: number; refused: number } | null>(null);
  const [error, setError] = useState('');
  useEffect(() => {
    setTo('');
    setResult(null);
    setError('');
  }, [sheetId]);

  const run = useSingleMutation({
    mutationFn: ({ ids, personId }: { ids: number[]; personId: number }) => bulkReassign(sheetId, ids, personId, user),
    onSuccess: async (r) => {
      // Moving claims changes people's claims, dues and every total: re-read the sheet's data.
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
      clearSelectedClaims();
      setResult(r);
    },
    onError: () => setError('The selected claims could not be moved.'),
  });

  if (!user || !sheet.data) return null;

  return (
    <section data-testid="bulk-reassign-panel">
      <select
        data-testid="bulk-reassign-to"
        aria-label="Move selected to"
        value={to}
        onChange={(e) => {
          setTo(e.target.value);
          setError('');
        }}
      >
        <option value="">Move to…</option>
        {(people.data ?? []).map((p) => (
          <option key={p.id} value={String(p.id)}>
            {p.name}
          </option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="bulk-reassign"
        disabled={run.isPending}
        onClick={() => {
          setResult(null);
          setError('');
          if (to === '') {
            setError('Choose the person to move the claims to.');
            return;
          }
          run.mutate({ ids: [...selected], personId: Number(to) });
        }}
      >
        Move selected ({selected.size})
      </button>{' '}
      {result && (
        <>
          Moved <span data-testid="bulk-reassigned">{result.reassigned}</span>, refused{' '}
          <span data-testid="bulk-reassign-refused">{result.refused}</span>
        </>
      )}
      {error && (
        <span data-testid="bulk-reassign-error" role="alert">
          {error}
        </span>
      )}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 17, Component: BulkReassign });
