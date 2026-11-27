import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../query/submitOnce';
import { AppHeader } from '../../slots/defs/appHeader';
import { putJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { sheetInfoKey, useSheetInfo } from './sheet';
import type { SheetInfo } from './sheet';

// The sheet's "today": shown and changeable here. Changing it re-reads the whole sheet, since every
// date-dependent value on it follows the sheet's today.
function SheetToday() {
  const [sheet] = useCurrentSheet();
  // a fresh form (no typed date, no old error) for each sheet loaded
  return <SheetTodayForm key={sheet} />;
}

function SheetTodayForm() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const info = useSheetInfo();
  const [date, setDate] = useState('');
  const queryClient = useQueryClient();
  const save = useMutation({
    mutationFn: (d: string) =>
      putJson<SheetInfo>(`/api/sheets/${encodeURIComponent(sheet)}/today`, { today: d.trim(), by: user }),
    onSuccess: async (s) => {
      queryClient.setQueryData(sheetInfoKey(s.id), s);
      await queryClient.invalidateQueries({ queryKey: ['sheet', s.id] });
    },
  });
  const submitSave = useSubmitOnce(save);

  if (!user || !sheet) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitSave(date);
  };

  return (
    <div data-testid="sheet-today-panel">
      <span>
        Today <strong data-testid="sheet-today">{info.data?.id === sheet ? info.data.today : ''}</strong>
      </span>
      <form onSubmit={submit}>
        <input
          data-testid="sheet-today-input"
          type="text"
          placeholder="yyyy-mm-dd"
          value={date}
          onChange={(e) => {
            setDate(e.target.value);
            save.reset();
          }}
        />
        <button type="submit" data-testid="sheet-today-save" disabled={save.isPending}>
          Set today
        </button>
        {save.isError && <span data-testid="sheet-error">Enter a valid date (yyyy-mm-dd).</span>}
      </form>
    </div>
  );
}

export const contribution = AppHeader.fill({ order: 20, Component: SheetToday });
