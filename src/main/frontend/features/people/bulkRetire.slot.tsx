import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { clearPersonSelection, usePersonSelection } from './usePersonSelection';

type Result = { retired: number };

/**
 * Retires every ticked person from a date (blank: the sheet's today), each in list order and
 * exactly as the row's retire would. Shows how many were retired; the count goes while the next
 * press runs. A refused press changes nothing and shows the error until the form is changed or
 * pressed again.
 */
function BulkRetire({ sheetId, user }: { sheetId: string; user: string }) {
  const selection = usePersonSelection(sheetId);
  const [date, setDate] = useState('');
  const queryClient = useQueryClient();
  const [retire, submit] = useSubmitOnce({
    mutationFn: (body: { ids: number[]; date: string | null; user: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/people/retire`, body),
    onSuccess: async () => {
      clearPersonSelection(sheetId);
      setDate('');
      // Retiring changes what counts in the live totals: re-read everything on the sheet.
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });

  return (
    <p>
      <label>
        Retire from{' '}
        <input
          type="date"
          data-testid="bulk-retire-date"
          value={date}
          onChange={(e) => {
            setDate(e.target.value);
            retire.reset();
          }}
        />
      </label>{' '}
      <button
        type="button"
        data-testid="bulk-retire"
        disabled={retire.isPending}
        onClick={() => submit({ ids: [...selection], date: date.trim() || null, user })}
      >
        Retire selected people
      </button>
      {retire.isSuccess && (
        <>
          {' '}Retired: <strong data-testid="bulk-retired">{retire.data.retired}</strong>
        </>
      )}
      {retire.isError && <span role="alert" data-testid="person-error"> The people could not be retired.</span>}
    </p>
  );
}

export const contribution = SheetBody.fill({ order: 11.5, Component: BulkRetire });
