import { useEffect, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PeopleTools } from '../../slots/defs/personRow';
import { claimsRootKey } from './claims';
import { dueKey } from '../due/due';
import { peopleKey } from '../people/people';
import { clearSelectedClaims, useSelectedClaims } from './selection';

type Result = { redated: number; refused: number };

/** Re-dates the selected claims together, and shows how many were re-dated and refused. */
function BulkRedate({ user, sheet }: { user: string; sheet: string }) {
  const queryClient = useQueryClient();
  const selected = useSelectedClaims();
  const [date, setDate] = useState('');
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState('');
  const once = useSubmitOnce();

  // a selection belongs to the sheet it was made on
  useEffect(() => {
    clearSelectedClaims();
    setDate('');
    setResult(null);
    setError('');
  }, [sheet]);

  const redate = useMutation({
    onSettled: once.release,
    mutationFn: (body: { ids: number[]; date: string | null }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/claims/bulk-redate`, { user, ...body }),
    onSuccess: async (r) => {
      clearSelectedClaims();
      setDate('');
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: peopleKey(sheet) }),
      ]);
      setResult(r);
    },
    onError: () => setError('The selected claims could not be re-dated.'),
  });

  const press = () => {
    setResult(null);
    setError('');
    const d = date.trim();
    if (d !== '' && !/^\d{4}-\d{2}-\d{2}$/.test(d)) {
      setError('Enter the new date as YYYY-MM-DD.');
      return;
    }
    if (!once.take()) return;
    redate.mutate({ ids: [...selected], date: d === '' ? null : d });
  };

  return (
    <div>
      <input
        data-testid="bulk-redate-date"
        aria-label="Re-date selected claims to"
        placeholder="YYYY-MM-DD"
        value={date}
        onChange={(e) => {
          setDate(e.target.value);
          setError('');
        }}
      />{' '}
      <button type="button" data-testid="bulk-redate" disabled={redate.isPending} onClick={press}>
        Re-date selected claims
      </button>
      {result && (
        <>
          {' '}
          Re-dated <span data-testid="bulk-redated">{result.redated}</span>, refused{' '}
          <span data-testid="bulk-redate-refused">{result.refused}</span>
        </>
      )}
      {error && (
        <p role="alert" data-testid="bulk-redate-error">
          {error}
        </p>
      )}
    </div>
  );
}

export const contribution = PeopleTools.fill({ order: 46, Component: BulkRedate });
