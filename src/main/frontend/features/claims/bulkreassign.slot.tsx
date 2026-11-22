import { useEffect, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PeopleTools } from '../../slots/defs/personRow';
import { claimsRootKey } from './claims';
import { dueKey } from '../due/due';
import { peopleKey, usePeople } from '../people/people';
import { clearSelectedClaims, useSelectedClaims } from './selection';

type Result = { reassigned: number; refused: number };

/** Moves the selected claims to one person together, and shows how many were moved and refused. */
function BulkReassign({ user, sheet }: { user: string; sheet: string }) {
  const queryClient = useQueryClient();
  const selected = useSelectedClaims();
  const people = usePeople(sheet);
  const [to, setTo] = useState('');
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState('');
  const once = useSubmitOnce();

  // a selection belongs to the sheet it was made on
  useEffect(() => {
    clearSelectedClaims();
    setTo('');
    setResult(null);
    setError('');
  }, [sheet]);

  const reassign = useMutation({
    onSettled: once.release,
    mutationFn: (body: { ids: number[]; toPersonId: number }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/claims/bulk-reassign`, { user, ...body }),
    onSuccess: async (r) => {
      clearSelectedClaims();
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: peopleKey(sheet) }),
      ]);
      setResult(r);
    },
    onError: () => setError('The selected claims could not be moved.'),
  });

  const press = () => {
    setResult(null);
    setError('');
    if (to === '') {
      setError('Choose the person to move the selected claims to.');
      return;
    }
    if (!once.take()) return;
    reassign.mutate({ ids: [...selected], toPersonId: Number(to) });
  };

  return (
    <div>
      <select
        data-testid="bulk-reassign-to"
        aria-label="Move selected claims to"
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
      <button type="button" data-testid="bulk-reassign" disabled={reassign.isPending} onClick={press}>
        Move selected claims
      </button>
      {result && (
        <>
          {' '}
          Moved <span data-testid="bulk-reassigned">{result.reassigned}</span>, refused{' '}
          <span data-testid="bulk-reassign-refused">{result.refused}</span>
        </>
      )}
      {error && (
        <p role="alert" data-testid="bulk-reassign-error">
          {error}
        </p>
      )}
    </div>
  );
}

export const contribution = PeopleTools.fill({ order: 45, Component: BulkReassign });
