import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { sheetKey, useSheet } from './sheetToday';
import type { SheetView } from './sheetToday';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { useSettings } from '../roles/roles';

/** Shows the sheet's today and changes it. */
function SheetToday({ sheetId, user }: { sheetId: string; user: string }) {
  const sheet = useSheet(sheetId, user);
  const parent = useSettings(sheetId).data?.parent ?? '';
  const [typed, setTyped] = useState('');
  const [error, setError] = useState('');
  const queryClient = useQueryClient();

  const save = useMutation({
    mutationFn: (today: string) =>
      postJson<SheetView>(`/api/sheets/${encodeURIComponent(sheetId)}/today`, { user, today }),
    onSuccess: async (saved) => {
      queryClient.setQueryData(sheetKey(sheetId), saved);
      // Everything on the sheet that depends on the date is re-read against the new today.
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
    onError: () => setError('That date could not be set as the sheet\'s today.'),
  });

  const archive = useMutation({
    mutationFn: () =>
      postJson<SheetView>(`/api/sheets/${encodeURIComponent(sheetId)}/archive`, { user }),
    onSuccess: async (saved) => {
      queryClient.setQueryData(sheetKey(sheetId), saved);
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
    onError: () => setError('The sheet could not be archived.'),
  });

  // The id of the last clone made from this screen; cleared while a clone is under way.
  const [cloneTo, setCloneTo] = useState('');
  const [clonedTo, setClonedTo] = useState('');
  const cloneSheet = useMutation({
    mutationFn: (toSheet: string) =>
      postJson<SheetView>(`/api/sheets/${encodeURIComponent(sheetId)}/clone`, { user, toSheet }),
    onSuccess: (made) => setClonedTo(made.id),
    onError: () => setError('The sheet could not be cloned to that id.'),
  });

  const once = useSubmitOnce();
  const archiveOnce = useSubmitOnce();
  const cloneOnce = useSubmitOnce();
  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const today = typed.trim();
    if (!/^\d{4}-\d{2}-\d{2}$/.test(today)) {
      setError('Enter a date (yyyy-mm-dd).');
      return;
    }
    once(() => save.mutateAsync(today));
  };

  return (
    <section data-testid="sheet-today-panel">
      <p>
        Today: <strong data-testid="sheet-today">{sheet.data?.today ?? ''}</strong>
      </p>
      <form onSubmit={submit}>
        <label>
          Set today{' '}
          <input
            type="date"
            data-testid="sheet-today-input"
            value={typed}
            onChange={(e) => {
              setTyped(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="sheet-today-save" disabled={save.isPending}>
          Set
        </button>
      </form>
      <p>
        Parent sheet: <strong data-testid="sheet-parent">{parent}</strong>
      </p>
      <p>
        Archived:{' '}
        <strong data-testid="sheet-archived">
          {sheet.data ? (sheet.data.archived ? 'yes' : 'no') : ''}
        </strong>{' '}
        <button
          type="button"
          data-testid="sheet-archive"
          disabled={archive.isPending}
          onClick={() => {
            setError('');
            archiveOnce(() => archive.mutateAsync());
          }}
        >
          Archive sheet
        </button>
      </p>
      <p>
        <label>
          Clone to{' '}
          <input
            type="text"
            data-testid="sheet-clone-to"
            placeholder="Sheet id"
            value={cloneTo}
            onChange={(e) => {
              setCloneTo(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <button
          type="button"
          data-testid="sheet-clone"
          disabled={cloneSheet.isPending}
          onClick={() => {
            setError('');
            setClonedTo('');
            const target = cloneTo.trim();
            if (target === '') {
              setError('Enter the sheet to clone to.');
              return;
            }
            cloneOnce(() => cloneSheet.mutateAsync(target));
          }}
        >
          Clone sheet
        </button>{' '}
        Last clone: <strong data-testid="sheet-cloned-to">{clonedTo}</strong>
      </p>
      {error && (
        <p role="alert" data-testid="sheet-error">
          {error}
        </p>
      )}
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 0, Component: SheetToday });
