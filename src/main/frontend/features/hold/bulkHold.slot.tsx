import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { peopleKey } from '../people/people';
import { claimsKey } from '../claims/claims';
import { usePersonSelection } from '../bulkgrade/personSelection';

type Result = { held: number };

const DATE = /^\d{4}-\d{2}-\d{2}$/;

/** Holds every selected person from a date (blank: the sheet's today) to an optional to-date, in
 *  list order, each as the row's Hold would; shows how many were held. */
function BulkHold({ sheetId, user }: { sheetId: string; user: string }) {
  const { ids, clear } = usePersonSelection(sheetId);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const hold = useMutation({
    mutationFn: (v: { ids: number[]; from: string; to: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/people/bulk-hold`, {
        user,
        ids: v.ids,
        from: v.from === '' ? null : v.from,
        to: v.to === '' ? null : v.to,
      }),
    onSuccess: async (r) => {
      clear();
      setFrom('');
      setTo('');
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]);
      setResult(r);
    },
    onError: () => setError('The selected people could not be held.'),
  });
  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    setResult(null);
    const f = from.trim();
    const t = to.trim();
    if ((f !== '' && !DATE.test(f)) || (t !== '' && !DATE.test(t))) {
      setError('Enter a date (yyyy-mm-dd).');
      return;
    }
    if (f !== '' && t !== '' && t < f) {
      setError('A hold cannot end before it starts.');
      return;
    }
    once(() => hold.mutateAsync({ ids, from: f, to: t }));
  };
  return (
    <form data-testid="bulk-hold-actions" onSubmit={submit}>
      <label>
        Hold selected from{' '}
        <input
          type="date"
          data-testid="bulk-hold-from"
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
          type="date"
          data-testid="bulk-hold-to"
          value={to}
          onChange={(e) => {
            setTo(e.target.value);
            setError('');
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="bulk-hold" disabled={hold.isPending}>
        Hold selected ({ids.length})
      </button>
      {result && (
        <span>
          {' '}Held <span data-testid="bulk-held">{result.held}</span>
        </span>
      )}
      {error && (
        <span role="alert" data-testid="bulk-hold-error">
          {error}
        </span>
      )}
    </form>
  );
}

export const contribution = SheetMain.fill({ order: 12.5, Component: BulkHold });
