import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { peopleKey } from '../people/people';
import { claimsKey } from '../claims/claims';
import { usePersonSelection } from './personSelection';

type Result = { retired: number };

/** Retires every selected person from a date (blank: the sheet's today), in list order, each as
 *  the row's Retire would; shows how many were retired. */
function BulkRetire({ sheetId, user }: { sheetId: string; user: string }) {
  const { ids, clear } = usePersonSelection(sheetId);
  const [from, setFrom] = useState('');
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const retire = useMutation({
    mutationFn: (v: { ids: number[]; from: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/people/bulk-retire`, {
        user,
        ids: v.ids,
        from: v.from === '' ? null : v.from,
      }),
    onSuccess: async (r) => {
      clear();
      setFrom('');
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]);
      setResult(r);
    },
    onError: () => setError('The selected people could not be retired.'),
  });
  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    setResult(null);
    const date = from.trim();
    if (date !== '' && !/^\d{4}-\d{2}-\d{2}$/.test(date)) {
      setError('Enter a date (yyyy-mm-dd).');
      return;
    }
    once(() => retire.mutateAsync({ ids, from: date }));
  };
  return (
    <form data-testid="bulk-retire-actions" onSubmit={submit}>
      <label>
        Retire selected from{' '}
        <input
          type="date"
          data-testid="bulk-retire-date"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            setError('');
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="bulk-retire" disabled={retire.isPending}>
        Retire selected ({ids.length})
      </button>
      {result && (
        <span>
          {' '}Retired <span data-testid="bulk-retired">{result.retired}</span>
        </span>
      )}
      {error && (
        <span role="alert" data-testid="bulk-retire-error">
          {error}
        </span>
      )}
    </form>
  );
}

export const contribution = SheetMain.fill({ order: 12, Component: BulkRetire });
