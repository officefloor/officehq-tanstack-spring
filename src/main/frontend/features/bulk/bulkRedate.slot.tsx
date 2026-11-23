import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { claimsKey } from '../claims/claims';
import { peopleKey } from '../people/people';
import { sheetKey } from '../sheet/sheetToday';
import { useClaimSelection } from './selection';

type Result = { redated: number; refused: number };

/** Re-dates every selected claim that can be re-dated to the entered date (in list order, each as
 *  its Re-date button would), and shows how many were re-dated and how many refused. */
function BulkRedate({ sheetId, user }: { sheetId: string; user: string }) {
  const { ids, clear } = useClaimSelection(sheetId);
  const [date, setDate] = useState('');
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const redate = useMutation({
    mutationFn: (v: { selected: number[]; date: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/bulk-redate`, {
        user,
        ids: v.selected,
        date: v.date,
      }),
    onSuccess: async (r) => {
      clear();
      setDate('');
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) }),
      ]);
      setResult(r);
    },
    onError: () => setError('The selected claims could not be re-dated.'),
  });
  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    setResult(null);
    const d = date.trim();
    if (!/^\d{4}-\d{2}-\d{2}$/.test(d)) {
      setError('Enter the new date (yyyy-mm-dd).');
      return;
    }
    once(() => redate.mutateAsync({ selected: ids, date: d }));
  };
  return (
    <form data-testid="bulk-redate-actions" onSubmit={submit}>
      <label>
        Re-date selected to{' '}
        <input
          type="date"
          data-testid="bulk-redate-date"
          value={date}
          onChange={(e) => {
            setDate(e.target.value);
            setError('');
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="bulk-redate" disabled={redate.isPending}>
        Re-date selected ({ids.length})
      </button>
      {result && (
        <span>
          {' '}Re-dated <span data-testid="bulk-redated">{result.redated}</span>, refused{' '}
          <span data-testid="bulk-redate-refused">{result.refused}</span>
        </span>
      )}
      {error && (
        <span role="alert" data-testid="bulk-redate-error">
          {error}
        </span>
      )}
    </form>
  );
}

export const contribution = SheetMain.fill({ order: 17.5, Component: BulkRedate });
