import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { AppBar } from '../../slots/defs/appBar';
import { useSession } from '../session/session';
import { useSheetId } from './sheet.slot';
import { sheetViewKey, useSheetView, type SheetView } from './today';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

// The sheet's "today": shown, and changeable. Changing it re-reads the whole sheet, since every
// date decision on it depends on it.
function SheetToday() {
  const qc = useQueryClient();
  const session = useSession();
  const sheet = useSheetId();
  const view = useSheetView(sheet);
  const [date, setDate] = useState('');
  const submitOnce = useSubmitOnce();
  const save = useMutation({
    mutationFn: (today: string) => {
      if (!DATE.test(today)) return Promise.reject(new Error('not a date'));
      return postJson<SheetView>(`/api/sheets/${encodeURIComponent(sheet)}/today`, { today });
    },
    onSuccess: async (s) => {
      // Re-read the rest of the sheet first, and only then show the new today, so the date shown
      // means the sheet has been read again (nothing of it is still fetching).
      const view = sheetViewKey(s.id);
      await qc.invalidateQueries({
        queryKey: ['sheet', s.id],
        predicate: (q) => JSON.stringify(q.queryKey) !== JSON.stringify(view),
      });
      qc.setQueryData(view, s);
    },
  });

  if (!session.data?.user || sheet === '') return null;

  return (
    <form
      data-testid="sheet-today-form"
      onSubmit={(e) => {
        e.preventDefault();
        submitOnce(() => {
          save.reset();
          return save.mutateAsync(date.trim());
        });
      }}
    >
      Today: <strong data-testid="sheet-today">{view.data?.today ?? ''}</strong>{' '}
      <input
        data-testid="sheet-today-input"
        placeholder="YYYY-MM-DD"
        value={date}
        onChange={(e) => {
          setDate(e.target.value);
          save.reset();
        }}
      />
      <button type="submit" data-testid="sheet-today-save" disabled={save.isPending}>
        Set today
      </button>
      {save.isError && (
        <span data-testid="sheet-error" role="alert">
          Enter a real date as YYYY-MM-DD.
        </span>
      )}
    </form>
  );
}

export const contribution = AppBar.fill({ order: 20, Component: SheetToday });
