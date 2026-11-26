import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useSheet, type SheetView } from './useSheet';

// The sheet's today: shown, and changeable. It starts as the real date; everything on the sheet
// that depends on the date uses it.
function SheetToday({ sheetId, user }: { sheetId: string; user: string }) {
  const sheet = useSheet(sheetId);
  const [date, setDate] = useState('');
  const queryClient = useQueryClient();
  const save = useSingleFlightMutation({
    mutationFn: (today: string) =>
      postJson<SheetView>(`/api/sheets/${encodeURIComponent(sheetId)}/today`, { today, user }),
    onSuccess: async (res) => {
      queryClient.setQueryData(['sheet', sheetId], res);
      // Everything kept for the sheet may depend on its today: re-read it all.
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });

  return (
    <section data-testid="sheet-today-panel">
      <form
        onSubmit={(e) => {
          e.preventDefault();
          save.reset();
          save.mutate(date.trim());
        }}
      >
        <p>
          Today: <strong data-testid="sheet-today">{sheet.data?.today ?? ''}</strong>
        </p>
        <label>
          Change today{' '}
          <input
            type="date"
            data-testid="sheet-today-input"
            value={date}
            onChange={(e) => {
              setDate(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="sheet-today-save" disabled={save.isPending}>
          Set today
        </button>
      </form>
      {save.isError && (
        <p role="alert" data-testid="sheet-error">
          Could not change the sheet's today.
        </p>
      )}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 0, Component: SheetToday });
