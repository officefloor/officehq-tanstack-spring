import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { poolsKey } from '../pools/pools';
import { clearPersonSelection, usePersonSelection } from './bulkGrade.slot';

// Holds every selected person from a date (blank: the sheet's today) to an optional date (blank: open-ended), in list
// order, exactly as each row's hold would. Shows how many were held; the count is cleared while a new press runs.
// A refusal changes nobody.
function BulkHold({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const ids = usePersonSelection(sheet);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const once = useSubmitOnce();
  const run = useMutation({
    mutationFn: (body: { ids: number[]; from: string; to: string }) =>
      postJson<{ held: number }>(`/api/sheets/${encodeURIComponent(sheet)}/people/bulk-hold`, body),
    onSuccess: async () => {
      clearPersonSelection(sheet);
      setFrom('');
      setTo('');
      await qc.invalidateQueries({ queryKey: poolsKey(sheet) });
      await qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });

  return (
    <p>
      <label>
        Hold from{' '}
        <input
          data-testid="bulk-hold-from"
          placeholder="YYYY-MM-DD"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            run.reset();
          }}
        />
      </label>{' '}
      <label>
        to{' '}
        <input
          data-testid="bulk-hold-to"
          placeholder="YYYY-MM-DD"
          value={to}
          onChange={(e) => {
            setTo(e.target.value);
            run.reset();
          }}
        />
      </label>{' '}
      <button
        type="button"
        data-testid="bulk-hold"
        disabled={run.isPending}
        onClick={() =>
          once(() => {
            run.reset();
            return run.mutateAsync({ ids: [...ids], from: from.trim(), to: to.trim() });
          })
        }
      >
        Hold selected people ({ids.size})
      </button>
      {run.isSuccess && (
        <>
          {' '}Held: <strong data-testid="bulk-held">{run.data.held}</strong>
        </>
      )}
      {run.isError && (
        <span data-testid="person-error" role="alert">
          {' '}The selected people could not be held; enter real dates as YYYY-MM-DD, the to-date not before the
          from-date.
        </span>
      )}
    </p>
  );
}

export const contributions = [HomePage.fill({ order: 19, Component: BulkHold })];
