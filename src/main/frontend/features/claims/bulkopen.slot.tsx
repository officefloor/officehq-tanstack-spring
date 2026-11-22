import { useEffect, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PeopleTools } from '../../slots/defs/personRow';
import { claimsRootKey } from './claims';
import { dueKey } from '../due/due';
import { peopleKey } from '../people/people';
import { clearSelectedClaims, useSelectedClaims } from './selection';

type Result = { opened: number; refused: number };

/** Opens the selected claims together, and shows how many were opened and refused. */
function BulkOpen({ user, sheet }: { user: string; sheet: string }) {
  const queryClient = useQueryClient();
  const selected = useSelectedClaims();
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState('');
  const once = useSubmitOnce();

  // a selection belongs to the sheet it was made on
  useEffect(() => {
    clearSelectedClaims();
    setResult(null);
    setError('');
  }, [sheet]);

  const open = useMutation({
    onSettled: once.release,
    mutationFn: (ids: number[]) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/claims/bulk-open`, { user, ids }),
    onSuccess: async (r) => {
      clearSelectedClaims();
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: peopleKey(sheet) }),
      ]);
      setResult(r);
    },
    onError: () => setError('The selected claims could not be opened.'),
  });

  const press = () => {
    setResult(null);
    setError('');
    if (!once.take()) return;
    open.mutate([...selected]);
  };

  return (
    <div>
      <button type="button" data-testid="bulk-open" disabled={open.isPending} onClick={press}>
        Open selected claims
      </button>
      {result && (
        <>
          {' '}
          Opened <span data-testid="bulk-opened">{result.opened}</span>, refused{' '}
          <span data-testid="bulk-refused">{result.refused}</span>
        </>
      )}
      {error && (
        <p role="alert" data-testid="bulk-open-error">
          {error}
        </p>
      )}
    </div>
  );
}

export const contribution = PeopleTools.fill({ order: 30, Component: BulkOpen });
