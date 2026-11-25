import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useSheet } from './useSheet';
import type { SheetView } from './useSheet';

/** The sheet's today: shown, and changeable. It starts as the real date. */
function SheetToday({ sheetId, user }: { sheetId: string; user: string }) {
  const sheet = useSheet(sheetId);
  const [date, setDate] = useState('');
  const queryClient = useQueryClient();
  const [save, submit] = useSubmitOnce({
    mutationFn: (today: string) =>
      putJson<SheetView>(`/api/sheets/${encodeURIComponent(sheetId)}/today`, { today, user }),
    onSuccess: async () => {
      // A new today can change everything on the sheet that depends on the date.
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });

  return (
    <form
      data-testid="sheet-today-form"
      onSubmit={(e) => {
        e.preventDefault();
        submit(date.trim());
      }}
    >
      Today: <strong data-testid="sheet-today">{sheet.data?.today ?? ''}</strong>{' '}
      <input
        type="date"
        data-testid="sheet-today-input"
        value={date}
        onChange={(e) => {
          setDate(e.target.value);
          save.reset();
        }}
      />{' '}
      <button type="submit" data-testid="sheet-today-save" disabled={save.isPending}>
        Set today
      </button>
      {save.isError && (
        <p role="alert" data-testid="sheet-error">
          Today must be a date.
        </p>
      )}
    </form>
  );
}

export const contribution = SheetBody.fill({ order: 0, Component: SheetToday });
