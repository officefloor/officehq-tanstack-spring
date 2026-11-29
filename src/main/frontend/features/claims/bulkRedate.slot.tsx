import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { clearSelection, useSelection } from './bulkOpen.slot';

type Result = { redated: number; refused: number };

// Re-dates every selected claim to the entered date by the rules of re-dating one, in list order (people
// in list order, a person's claims newest first), as the signed-in user; each that cannot be re-dated is
// left as it is. Shows how many were re-dated and how many refused; the counts are cleared while a new
// press runs.
function BulkRedate({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const ids = useSelection(sheet);
  const [date, setDate] = useState('');
  const once = useSubmitOnce();
  const run = useMutation({
    mutationFn: (v: { ids: number[]; date: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/claims/bulk-redate`, v),
    onSuccess: async () => {
      clearSelection(sheet);
      await qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });

  return (
    <p>
      <input
        type="date"
        data-testid="bulk-redate-date"
        value={date}
        onChange={(e) => {
          setDate(e.target.value);
          if (!run.isPending) run.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="bulk-redate"
        disabled={run.isPending}
        onClick={() =>
          once(() => {
            run.reset();
            return run.mutateAsync({ ids: [...ids], date });
          })
        }
      >
        Re-date selected claims ({ids.size})
      </button>
      {run.isSuccess && (
        <>
          {' '}Re-dated: <strong data-testid="bulk-redated">{run.data.redated}</strong>
          {' '}Refused: <strong data-testid="bulk-redate-refused">{run.data.refused}</strong>
        </>
      )}
      {run.isError && (
        <span data-testid="bulk-redate-error" role="alert">
          {' '}The selected claims could not be re-dated; enter a date and try again.
        </span>
      )}
    </p>
  );
}

export const contribution = HomePage.fill({ order: 17.3, Component: BulkRedate });
