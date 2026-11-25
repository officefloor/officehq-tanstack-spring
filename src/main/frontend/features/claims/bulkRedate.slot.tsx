import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { clearClaimSelection, useClaimSelection } from './useClaimSelection';

type Result = { redated: number; refused: number };

/**
 * Re-dates every ticked claim to the entered date at once (blank: the sheet's today), each in list
 * order (people in list order, newest claim first within a person) by the rules of re-dating one
 * claim; one that cannot be re-dated is left as it is. Shows how many were re-dated and how many
 * refused; the counts go while the next press runs.
 */
function BulkRedate({ sheetId, user }: { sheetId: string; user: string }) {
  const selection = useClaimSelection(sheetId);
  const [date, setDate] = useState('');
  const queryClient = useQueryClient();
  const [redate, submit] = useSubmitOnce({
    mutationFn: (body: { ids: number[]; date: string | null; user: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/redate`, body),
    onSuccess: async () => {
      clearClaimSelection(sheetId);
      // the claims and every figure that follows them
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });

  return (
    <p>
      <input
        type="date"
        data-testid="bulk-redate-date"
        aria-label="Re-date selected claims to"
        value={date}
        onChange={(e) => { redate.reset(); setDate(e.target.value); }}
      />{' '}
      <button
        type="button"
        data-testid="bulk-redate"
        disabled={redate.isPending}
        onClick={() => submit({ ids: [...selection], date: date.trim() === '' ? null : date, user })}
      >
        Re-date selected claims
      </button>
      {redate.isSuccess && (
        <>
          {' '}Re-dated: <strong data-testid="bulk-redated">{redate.data.redated}</strong>{' '}
          Refused: <strong data-testid="bulk-redate-refused">{redate.data.refused}</strong>
        </>
      )}
      {redate.isError && <span role="alert" data-testid="bulk-redate-error"> The claims could not be re-dated.</span>}
    </p>
  );
}

export const contribution = SheetBody.fill({ order: 22.7, Component: BulkRedate });
