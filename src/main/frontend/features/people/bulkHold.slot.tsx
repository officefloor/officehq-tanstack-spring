import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { clearPersonSelection, usePersonSelection } from './usePersonSelection';

type Result = { held: number };

/**
 * Holds every ticked person from a from-date (blank: the sheet's today) to a to-date (blank:
 * open-ended), each in list order and exactly as the row's hold would. Shows how many were held;
 * the count goes while the next press runs. A refused press changes nothing and shows the error
 * until the form is changed or pressed again.
 */
function BulkHold({ sheetId, user }: { sheetId: string; user: string }) {
  const selection = usePersonSelection(sheetId);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const queryClient = useQueryClient();
  const [hold, submit] = useSubmitOnce({
    mutationFn: (body: { ids: number[]; from: string | null; to: string | null; user: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/people/hold`, body),
    onSuccess: async () => {
      clearPersonSelection(sheetId);
      setFrom('');
      setTo('');
      // A hold changes what counts in the live totals: re-read everything on the sheet.
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
  const field = (set: (v: string) => void) => (e: React.ChangeEvent<HTMLInputElement>) => {
    set(e.target.value);
    hold.reset();
  };

  return (
    <p>
      <label>
        Hold from{' '}
        <input type="date" data-testid="bulk-hold-from" value={from} onChange={field(setFrom)} />
      </label>{' '}
      <label>
        to <input type="date" data-testid="bulk-hold-to" value={to} onChange={field(setTo)} />
      </label>{' '}
      <button
        type="button"
        data-testid="bulk-hold"
        disabled={hold.isPending}
        onClick={() => submit({ ids: [...selection], from: from.trim() || null, to: to.trim() || null, user })}
      >
        Hold selected people
      </button>
      {hold.isSuccess && (
        <>
          {' '}Held: <strong data-testid="bulk-held">{hold.data.held}</strong>
        </>
      )}
      {hold.isError && <span role="alert" data-testid="person-error"> The people could not be held.</span>}
    </p>
  );
}

export const contribution = SheetBody.fill({ order: 11.6, Component: BulkHold });
