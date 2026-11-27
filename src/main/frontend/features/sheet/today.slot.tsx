import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useSheet, type SheetView } from './useSheet';
import { useSettings } from '../access/useAccess';

// The sheet's today: shown, and changeable. It starts as the real date; everything on the sheet
// that depends on the date uses it. A steward may archive the sheet here: an archived sheet stays
// visible, and every change to it is refused. The sheet's parent sheet (set in the settings) is shown
// here too; nothing when it has none. A steward may clone the sheet to another, never used, id; the
// id of the clone last made shows once it is made.
function SheetToday({ sheetId, user }: { sheetId: string; user: string }) {
  const sheet = useSheet(sheetId);
  const settings = useSettings(sheetId);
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

  const [cloneTo, setCloneTo] = useState('');
  const clone = useSingleFlightMutation({
    mutationFn: (to: string) =>
      postJson<{ to: string }>(`/api/sheets/${encodeURIComponent(sheetId)}/clone`, { to, user }),
  });
  const resetAll = () => {
    save.reset();
    archive.reset();
    clone.reset();
  };

  return (
    <section data-testid="sheet-today-panel">
      <form
        onSubmit={(e) => {
          e.preventDefault();
          resetAll();
          save.mutate(date.trim());
        }}
      >
        <p>
          Today: <strong data-testid="sheet-today">{sheet.data?.realToday ?? sheet.data?.today ?? ''}</strong>
        </p>
        <label>
          Change today{' '}
          <input
            type="date"
            data-testid="sheet-today-input"
            value={date}
            onChange={(e) => {
              setDate(e.target.value);
              resetAll();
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
            resetAll();
            archive.mutate();
          }}
        >
          Archive sheet
        </button>
      </p>
      <p>
        Parent sheet: <strong data-testid="sheet-parent">{settings.data?.parent ?? ''}</strong>
      </p>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          resetAll();
          clone.mutate(cloneTo.trim());
        }}
      >
        <label>
          Clone to sheet{' '}
          <input
            data-testid="sheet-clone-to"
            value={cloneTo}
            onChange={(e) => {
              setCloneTo(e.target.value);
              resetAll();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="sheet-clone" disabled={clone.isPending}>
          Clone sheet
        </button>{' '}
        Cloned to: <strong data-testid="sheet-cloned-to">{clone.isSuccess ? clone.data.to : ''}</strong>
      </form>
      {(save.isError || archive.isError || clone.isError) && (
        <p role="alert" data-testid="sheet-error">
          {clone.isError
            ? 'Could not clone the sheet.'
            : archive.isError
              ? 'Could not archive the sheet.'
              : "Could not change the sheet's today."}
        </p>
      )}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 0, Component: SheetToday });
