import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useSheet, type SheetView } from './useSheet';

// The sheet's today: shown, and changeable. It starts as the real date; everything on the sheet
// that depends on the date uses it. A steward may archive the sheet here: an archived sheet stays
// visible, and every change to it is refused.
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

  const archive = useSingleFlightMutation({
    mutationFn: () => postJson<SheetView>(`/api/sheets/${encodeURIComponent(sheetId)}/archive`, { user }),
    onSuccess: async (res) => {
      queryClient.setQueryData(['sheet', sheetId], res);
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId], exact: true });
    },
  });

  return (
    <section data-testid="sheet-today-panel">
      <form
        onSubmit={(e) => {
          e.preventDefault();
          save.reset();
          archive.reset();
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
              archive.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="sheet-today-save" disabled={save.isPending}>
          Set today
        </button>
      </form>
      <p>
        Archived: <strong data-testid="sheet-archived">{sheet.data ? (sheet.data.archived ? 'yes' : 'no') : ''}</strong>{' '}
        <button
          type="button"
          data-testid="sheet-archive"
          disabled={archive.isPending}
          onClick={() => {
            save.reset();
            archive.reset();
            archive.mutate();
          }}
        >
          Archive sheet
        </button>
      </p>
      {(save.isError || archive.isError) && (
        <p role="alert" data-testid="sheet-error">
          {archive.isError ? 'Could not archive the sheet.' : "Could not change the sheet's today."}
        </p>
      )}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 0, Component: SheetToday });
