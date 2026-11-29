import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { getAsOf } from '../../api/asOf';
import { getPreview } from '../../api/preview';
import { HttpError, postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { AppBar } from '../../slots/defs/appBar';
import { useSession } from '../session/session';
import { useSheetId } from './sheet.slot';
import { sheetViewKey, useSheetView, type SheetView } from './today';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

// The sheet's "today": shown, and changeable. Changing it re-reads the whole sheet, since every
// date decision on it depends on it. Beside it, whether the sheet is archived, and the button a
// steward archives it with. Both actions share the sheet's one error element.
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
      // a screen set to a preview date shows the sheet as if that were its today: the view is re-read with it
      if (getPreview() === '') qc.setQueryData(view, s);
      else await qc.invalidateQueries({ queryKey: view });
    },
  });

  const archive = useMutation({
    mutationFn: () => postJson<SheetView>(`/api/sheets/${encodeURIComponent(sheet)}/archive`, {}),
    onSuccess: (s) =>
      getPreview() === '' ? qc.setQueryData(sheetViewKey(s.id), s) : qc.invalidateQueries({ queryKey: sheetViewKey(s.id) }),
  });

  // Clone the sheet to another id (a steward only, to an id never used). The last clone made from this screen shows
  // beside the button, for the sheet it was made from.
  const [cloneTo, setCloneTo] = useState('');
  const [cloned, setCloned] = useState<{ from: string; to: string } | null>(null);
  const clone = useMutation({
    mutationFn: (to: string) =>
      postJson<SheetView>(`/api/sheets/${encodeURIComponent(sheet)}/clone`, { to }),
    onSuccess: (_s, to) => setCloned({ from: sheet, to }),
  });
  const resetAll = () => {
    save.reset();
    archive.reset();
    clone.reset();
  };

  if (!session.data?.user || sheet === '') return null;

  const error = save.error ?? archive.error ?? clone.error;
  const status = error instanceof HttpError ? error.status : 0;

  return (
    <form
      data-testid="sheet-today-form"
      onSubmit={(e) => {
        e.preventDefault();
        submitOnce(() => {
          resetAll();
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
          resetAll();
        }}
      />
      <button type="submit" data-testid="sheet-today-save" disabled={save.isPending}>
        Set today
      </button>
      {' '}Archived: <strong data-testid="sheet-archived">{view.data ? (view.data.archived ? 'yes' : 'no') : ''}</strong>{' '}
      <button
        type="button"
        data-testid="sheet-archive"
        disabled={archive.isPending}
        onClick={() =>
          submitOnce(() => {
            resetAll();
            return archive.mutateAsync();
          })
        }
      >
        Archive sheet
      </button>{' '}
      <input
        data-testid="sheet-clone-to"
        placeholder="Clone to sheet id"
        value={cloneTo}
        onChange={(e) => {
          setCloneTo(e.target.value);
          resetAll();
        }}
      />
      <button
        type="button"
        data-testid="sheet-clone"
        disabled={clone.isPending}
        onClick={() =>
          submitOnce(() => {
            resetAll();
            return clone.mutateAsync(cloneTo.trim());
          })
        }
      >
        Clone sheet
      </button>
      {' '}Cloned to: <strong data-testid="sheet-cloned-to">{cloned && cloned.from === sheet ? cloned.to : ''}</strong>
      {error && (
        <span data-testid="sheet-error" role="alert">
          {clone.isError
            ? status === 403
              ? ' Only a steward may clone the sheet.'
              : status === 409
                ? getAsOf() !== ''
                  ? ' The sheet is shown as of a past date: it cannot be cloned now.'
                  : ' That sheet id has already been used: clone to a new one.'
                : " Enter a sheet id to clone to (letters, digits, '.', '_' or '-')."
            : status === 409
              ? getAsOf() !== ''
                ? ' The sheet is shown as of a past date: nothing on it can be changed.'
                : ' The sheet is archived: nothing on it can be changed.'
              : status === 403
                ? archive.isError
                  ? ' Only a steward may archive the sheet.'
                  : ' You may not change this sheet.'
                : ' Enter a real date as YYYY-MM-DD.'}
        </span>
      )}
    </form>
  );
}

export const contribution = AppBar.fill({ order: 20, Component: SheetToday });
