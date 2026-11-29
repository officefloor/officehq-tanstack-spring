import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { clearPersonSelection, usePersonSelection } from './bulkGrade.slot';

// Retires every selected person from a date (blank: the sheet's today), in list order, exactly as each row's
// retire would. Shows how many were retired; the count is cleared while a new press runs. A refusal changes nobody.
function BulkRetire({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const ids = usePersonSelection(sheet);
  const [from, setFrom] = useState('');
  const once = useSubmitOnce();
  const run = useMutation({
    mutationFn: (body: { ids: number[]; from: string }) =>
      postJson<{ retired: number }>(`/api/sheets/${encodeURIComponent(sheet)}/people/bulk-retire`, body),
    onSuccess: async () => {
      clearPersonSelection(sheet);
      setFrom('');
      await qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });

  return (
    <p>
      <label>
        Retire from{' '}
        <input
          data-testid="bulk-retire-date"
          placeholder="YYYY-MM-DD"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            run.reset();
          }}
        />
      </label>{' '}
      <button
        type="button"
        data-testid="bulk-retire"
        disabled={run.isPending}
        onClick={() =>
          once(() => {
            run.reset();
            return run.mutateAsync({ ids: [...ids], from: from.trim() });
          })
        }
      >
        Retire selected people ({ids.size})
      </button>
      {run.isSuccess && (
        <>
          {' '}Retired: <strong data-testid="bulk-retired">{run.data.retired}</strong>
        </>
      )}
      {run.isError && (
        <span data-testid="person-error" role="alert">
          {' '}The selected people could not be retired; check the date (YYYY-MM-DD) and try again.
        </span>
      )}
    </p>
  );
}

export const contributions = [HomePage.fill({ order: 19, Component: BulkRetire })];
