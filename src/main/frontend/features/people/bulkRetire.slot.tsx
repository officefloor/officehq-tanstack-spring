import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { usePersonSelection } from './usePersonSelection';

type BulkRetireResult = { retired: number; refused: number };

// Retire the ticked people from a date (blank: the sheet's today, decided by the server). Each is
// retired in list order exactly as the row's retire would; shows how many were retired. The count
// goes while it runs.
function BulkRetire({ sheetId, user }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const { selected, clear } = usePersonSelection(sheetId);
  const [date, setDate] = useState('');
  const retire = useSingleFlightMutation({
    mutationFn: (v: { ids: number[]; date: string }) =>
      postJson<BulkRetireResult>(`/api/sheets/${encodeURIComponent(sheetId)}/people/bulk-retire`, {
        ids: v.ids,
        date: v.date || null,
        user,
      }),
    onSuccess: () => {
      clear();
      setDate('');
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] }),
  });

  return (
    <section data-testid="bulk-retire-section">
      <h2>Retire selected people</h2>
      <p>
        {selected.size} selected{' '}
        <label>
          From{' '}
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
          onClick={() => {
            retire.reset();
            retire.mutate({ ids: [...selected], date: date.trim() });
          }}
        >
          Retire selected
        </button>
      </p>
      {retire.isSuccess && (
        <p>
          Retired <span data-testid="bulk-retired">{retire.data.retired}</span>.
        </p>
      )}
      {retire.isError && (
        <p role="alert" data-testid="person-error">
          The selected people could not be retired.
        </p>
      )}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 11.6, Component: BulkRetire });
