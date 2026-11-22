import { useState } from 'react';
import type { FormEvent } from 'react';
import { useSubmitOnce } from '../../api/submitOnce';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { sheetTodayKey, useSheetParent, useSheetView } from './today';
import type { SheetView } from './today';

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

function validDate(s: string): boolean {
  if (!ISO_DATE.test(s)) return false;
  const [y, m, d] = s.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d));
  return dt.getUTCFullYear() === y && dt.getUTCMonth() === m - 1 && dt.getUTCDate() === d;
}

/** Shows the sheet's today and lets it be changed. */
function SheetToday({ user, sheet }: { user: string; sheet: string }) {
  const view = useSheetView(sheet);
  const today = view?.today;
  const parent = useSheetParent(sheet);
  const [input, setInput] = useState('');
  const [error, setError] = useState('');
  const queryClient = useQueryClient();

  const once = useSubmitOnce();
  const save = useMutation({
    onSettled: once.release,
    mutationFn: (date: string) =>
      postJson<SheetView>(`/api/sheets/${encodeURIComponent(sheet)}/today`, { user, today: date }),
    onSuccess: (saved) => {
      queryClient.setQueryData(sheetTodayKey(sheet), saved);
      // Everything on the sheet that depends on the date is re-read.
      void queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
    onError: () => setError('That date could not be set as today.'),
  });

  const archiveOnce = useSubmitOnce();
  const archive = useMutation({
    onSettled: archiveOnce.release,
    mutationFn: () =>
      postJson<SheetView>(`/api/sheets/${encodeURIComponent(sheet)}/archive`, { user }),
    onSuccess: (saved) => queryClient.setQueryData(sheetTodayKey(sheet), saved),
    onError: () => setError('The sheet could not be archived.'),
  });

  // Clone the sheet to another, never-used id (stewards only); shows the id it was cloned to.
  const [cloneTo, setCloneTo] = useState('');
  const [clonedTo, setClonedTo] = useState('');
  const cloneOnce = useSubmitOnce();
  const clone = useMutation({
    onSettled: cloneOnce.release,
    mutationFn: (to: string) =>
      postJson<{ to: string }>(`/api/sheets/${encodeURIComponent(sheet)}/clone`, { user, to }),
    onSuccess: (made) => setClonedTo(made.to),
    onError: () => setError('The sheet could not be cloned to that id.'),
  });

  const onClone = () => {
    setError('');
    setClonedTo('');
    const to = cloneTo.trim();
    if (!to) {
      setError('Type a sheet id to clone to.');
      return;
    }
    if (!cloneOnce.take()) return;
    clone.mutate(to);
  };

  const onArchive = () => {
    setError('');
    if (!archiveOnce.take()) return;
    archive.mutate();
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const date = input.trim();
    if (!validDate(date)) {
      setError('Type a date as YYYY-MM-DD.');
      return;
    }
    if (!once.take()) return;
    save.mutate(date);
  };

  return (
    <form onSubmit={submit} data-testid="sheet-today-form">
      Today: <strong data-testid="sheet-today">{today ?? ''}</strong>{' '}
      <input
        data-testid="sheet-today-input"
        placeholder="YYYY-MM-DD"
        value={input}
        onChange={(e) => {
          setInput(e.target.value);
          setError('');
        }}
      />{' '}
      <button type="submit" data-testid="sheet-today-save" disabled={save.isPending}>
        Set today
      </button>
      {' '}Archived: <strong data-testid="sheet-archived">{view ? (view.archived ? 'yes' : 'no') : ''}</strong>{' '}
      Parent sheet: <strong data-testid="sheet-parent">{parent ?? ''}</strong>{' '}
      <button type="button" data-testid="sheet-archive" onClick={onArchive} disabled={archive.isPending}>
        Archive sheet
      </button>
      {' '}
      <input
        data-testid="sheet-clone-to"
        placeholder="Clone to sheet id"
        value={cloneTo}
        onChange={(e) => {
          setCloneTo(e.target.value);
          setError('');
        }}
        onKeyDown={(e) => {
          if (e.key === 'Enter') {
            e.preventDefault();
            onClone();
          }
        }}
      />{' '}
      <button type="button" data-testid="sheet-clone" onClick={onClone} disabled={clone.isPending}>
        Clone sheet
      </button>
      {' '}Cloned to: <strong data-testid="sheet-cloned-to">{clonedTo}</strong>
      {error && (
        <p role="alert" data-testid="sheet-error">
          {error}
        </p>
      )}
    </form>
  );
}

export const contribution = SheetPanels.fill({ order: 0, Component: SheetToday });
