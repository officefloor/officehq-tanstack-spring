import { useEffect, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PeopleTools } from '../../slots/defs/personRow';
import { clearSelectedPeople, useSelectedPeople } from '../people/selection';
import { clearPersonErrors } from '../people/personError';
import { sheetKey } from '../session/session';

type Result = { held: number };

const DATE = /^\d{4}-\d{2}-\d{2}$/;

/**
 * Holds the selected people together from a date (blank: the sheet's today) to an optional
 * to-date, each exactly as the row's hold would, and shows how many were held.
 */
function BulkHold({ user, sheet }: { user: string; sheet: string }) {
  const queryClient = useQueryClient();
  const selected = useSelectedPeople();
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState('');
  const once = useSubmitOnce();

  // a selection belongs to the sheet it was made on
  useEffect(() => {
    setResult(null);
    setError('');
  }, [sheet]);

  const apply = useMutation({
    onSettled: once.release,
    mutationFn: (body: { ids: number[]; from: string | null; to: string | null }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/people/bulk-hold`, { user, ...body }),
    onSuccess: async (r) => {
      clearSelectedPeople();
      setFrom('');
      setTo('');
      // a hold moves pool cuts, dues and totals across the sheet
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheet) });
      setResult(r);
    },
    onError: () => setError('The selected people could not be held.'),
  });

  const field = (set: (v: string) => void) => (e: { target: { value: string } }) => {
    set(e.target.value);
    setError('');
  };

  const press = () => {
    setResult(null);
    setError('');
    // holding the selected people is the next action on their rows: their old row errors go
    clearPersonErrors(sheet, selected);
    const f = from.trim();
    const t = to.trim();
    if ((f !== '' && !DATE.test(f)) || (t !== '' && !DATE.test(t))) {
      setError('Type dates as YYYY-MM-DD (a blank from-date is today, a blank to-date has no end).');
      return;
    }
    if (f !== '' && t !== '' && t < f) {
      setError('A hold cannot end before it starts.');
      return;
    }
    if (!once.take()) return;
    apply.mutate({ ids: [...selected], from: f === '' ? null : f, to: t === '' ? null : t });
  };

  return (
    <div>
      <label>
        Hold selected from{' '}
        <input data-testid="bulk-hold-from" placeholder="YYYY-MM-DD (blank: today)" value={from} onChange={field(setFrom)} />
      </label>{' '}
      <label>
        to{' '}
        <input data-testid="bulk-hold-to" placeholder="YYYY-MM-DD (blank: no end)" value={to} onChange={field(setTo)} />
      </label>{' '}
      <button type="button" data-testid="bulk-hold" disabled={apply.isPending} onClick={press}>
        Hold
      </button>
      {result && (
        <>
          {' '}
          Held <span data-testid="bulk-held">{result.held}</span>
        </>
      )}
      {error && (
        <p role="alert" data-testid="person-error">
          {error}
        </p>
      )}
    </div>
  );
}

export const contribution = PeopleTools.fill({ order: 43, Component: BulkHold });
