import { useEffect, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PeopleTools } from '../../slots/defs/personRow';
import { clearSelectedPeople, useSelectedPeople } from '../people/selection';
import { clearPersonErrors } from '../people/personError';
import { sheetKey } from '../session/session';

type Result = { retired: number };

/** Retires the selected people from a date (blank: the sheet's today), and shows how many were retired. */
function BulkRetire({ user, sheet }: { user: string; sheet: string }) {
  const queryClient = useQueryClient();
  const selected = useSelectedPeople();
  const [date, setDate] = useState('');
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
    mutationFn: (body: { ids: number[]; from: string | null }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/people/bulk-retire`, { user, ...body }),
    onSuccess: async (r) => {
      clearSelectedPeople();
      setDate('');
      // a retirement moves dues, totals and summaries across the sheet
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheet) });
      setResult(r);
    },
    onError: () => setError('The selected people could not be retired.'),
  });

  const press = () => {
    setResult(null);
    setError('');
    // retiring the selected people is the next action on their rows: their old row errors go
    clearPersonErrors(sheet, selected);
    const d = date.trim();
    if (d !== '' && !/^\d{4}-\d{2}-\d{2}$/.test(d)) {
      setError('Type a date as YYYY-MM-DD, or leave it blank for today.');
      return;
    }
    if (!once.take()) return;
    apply.mutate({ ids: [...selected], from: d === '' ? null : d });
  };

  return (
    <div>
      <label>
        Retire selected from{' '}
        <input
          data-testid="bulk-retire-date"
          placeholder="YYYY-MM-DD"
          value={date}
          onChange={(e) => {
            setDate(e.target.value);
            setError('');
          }}
        />
      </label>{' '}
      <button type="button" data-testid="bulk-retire" disabled={apply.isPending} onClick={press}>
        Retire
      </button>
      {result && (
        <>
          {' '}
          Retired <span data-testid="bulk-retired">{result.retired}</span>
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

export const contribution = PeopleTools.fill({ order: 42, Component: BulkRetire });
