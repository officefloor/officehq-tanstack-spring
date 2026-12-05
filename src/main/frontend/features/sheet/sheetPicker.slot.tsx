import { useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { AppHeader } from '../../slots/defs/appHeader';
import { useCurrentUser, useSheetId } from '../session/session';
import { useClaims } from '../claims/claimsQuery';
import { usePeople } from '../people/peopleQuery';
import { useSettings } from '../settings/settingsQuery';
import { requestPreview } from '../../api/http';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { postArchive, postClone, putToday, sheetKey, useSheet, useSheetRealToday } from './sheetQuery';
import type { Sheet } from './sheetQuery';

// Sheet picker: type a sheet id and load it. Loading an id again re-reads it from the store.
function SheetPicker() {
  const [user] = useCurrentUser();
  const [sheetId, setSheetId] = useSheetId();
  const queryClient = useQueryClient();
  const [input, setInput] = useState('');
  const [formError, setFormError] = useState('');
  const sheet = useSheet(sheetId, user);
  // Under a preview date the sheet's figures are read as if its today were that date; the today
  // shown here is still the sheet's own.
  const [preview] = useSearchParam('preview', asString);
  const realToday = useSheetRealToday(sheetId, user, preview);
  // A change answers with the sheet at its real today: under a preview date it is re-read instead.
  const storeSheet = (saved: Sheet) => {
    if (requestPreview()) {
      void queryClient.invalidateQueries({ queryKey: sheetKey(saved.id) });
    } else {
      queryClient.setQueryData(sheetKey(saved.id), saved);
    }
  };
  // The sheet counts as loaded once its people and claims are on screen too, not only its record.
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const claims = useClaims(sheetId, user, sheet.isSuccess);
  const rowsLoaded = !people.isPending && !claims.isPending;
  // The sheet whose rates this one falls back to (nothing when none).
  const settings = useSettings(sheetId, user, sheet.isSuccess);
  const [todayInput, setTodayInput] = useState('');
  const [todayError, setTodayError] = useState('');
  const saveToday = useSingleMutation({
    mutationFn: (today: string) => putToday(sheetId, today, user),
    onSuccess: (saved) => {
      // Everything on the sheet that depends on the date is re-read against the new today.
      storeSheet(saved);
      void queryClient.invalidateQueries({ predicate: (q) => q.queryKey[0] !== 'sheet' });
      // The settings shown are those in force on the sheet's today.
      void queryClient.invalidateQueries({ queryKey: [...sheetKey(saved.id), 'settings'] });
      // A today change may close periods past their grace days.
      void queryClient.invalidateQueries({ queryKey: [...sheetKey(saved.id), 'periods'] });
      // A plan's next dates are those after the sheet's today.
      void queryClient.invalidateQueries({ queryKey: [...sheetKey(saved.id), 'plans'] });
      // A today change writes the people's snapshot lines.
      void queryClient.invalidateQueries({ queryKey: [...sheetKey(saved.id), 'snapshots'] });
    },
    onError: () => setTodayError('That date could not be set as the sheet\'s today.'),
  });

  const [archiveError, setArchiveError] = useState('');
  const archive = useSingleMutation({
    mutationFn: () => postArchive(sheetId, user),
    onSuccess: (saved) => storeSheet(saved),
    onError: () => setArchiveError('The sheet could not be archived.'),
  });

  // Clone the sheet to another id: the id it was cloned to is shown once done.
  const [cloneTo, setCloneTo] = useState('');
  const [clonedTo, setClonedTo] = useState('');
  const [cloneError, setCloneError] = useState('');
  const makeClone = useSingleMutation({
    mutationFn: (to: string) => postClone(sheetId, to, user),
    onSuccess: (made) => {
      setClonedTo(made.to);
      // The clone is a new sheet: drop anything cached for its id.
      void queryClient.resetQueries({ queryKey: sheetKey(made.to) });
    },
    onError: () => setCloneError('The sheet could not be cloned to that id.'),
  });

  if (!user) return null;

  const clearActionErrors = () => {
    setTodayError('');
    setArchiveError('');
    setCloneError('');
  };

  const submitClone = (e: FormEvent) => {
    e.preventDefault();
    clearActionErrors();
    setClonedTo('');
    const to = cloneTo.trim();
    if (!/^[A-Za-z0-9._-]{1,100}$/.test(to)) {
      setCloneError('A sheet id is letters, digits, dots, dashes or underscores.');
      return;
    }
    makeClone.mutate(to);
  };

  const load = (e: FormEvent) => {
    e.preventDefault();
    const id = input.trim();
    if (!/^[A-Za-z0-9._-]{1,100}$/.test(id)) {
      setFormError('A sheet id is letters, digits, dots, dashes or underscores.');
      return;
    }
    setFormError('');
    setTodayError('');
    setArchiveError('');
    setCloneError('');
    setClonedTo('');
    // Drop whatever was cached for this id so the screen shows what the store holds now.
    void queryClient.resetQueries({ queryKey: sheetKey(id) });
    setSheetId(id);
  };

  const submitToday = (e: FormEvent) => {
    e.preventDefault();
    clearActionErrors();
    const today = todayInput.trim();
    if (!/^\d{4}-\d{2}-\d{2}$/.test(today) || !isRealDate(today)) {
      setTodayError('Today is a date, yyyy-mm-dd.');
      return;
    }
    saveToday.mutate(today);
  };

  const error =
    formError || todayError || archiveError || cloneError || (sheet.isError ? 'The sheet could not be loaded.' : '');

  return (
    <>
    <form onSubmit={load}>
      <label>
        Sheet{' '}
        <input
          data-testid="sheet-id-input"
          value={input}
          onChange={(e) => {
            setInput(e.target.value);
            setFormError('');
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="sheet-load">
        Load
      </button>{' '}
      {sheet.data && rowsLoaded && (
        <span>
          Active sheet: <strong data-testid="sheet-current-id">{sheet.data.id}</strong>
        </span>
      )}
      {error && <span data-testid="sheet-error" role="alert">{error}</span>}
    </form>
    {sheet.data && (
      <form onSubmit={submitToday}>
        Today: <strong data-testid="sheet-today">{preview ? (realToday.data ?? '') : sheet.data.today}</strong>{' '}
        <input
          type="date"
          data-testid="sheet-today-input"
          aria-label="Sheet today"
          value={todayInput}
          onChange={(e) => {
            setTodayInput(e.target.value);
            setTodayError('');
            setArchiveError('');
          }}
        />{' '}
        <button type="submit" data-testid="sheet-today-save" disabled={saveToday.isPending}>
          Set today
        </button>{' '}
        Archived: <strong data-testid="sheet-archived">{sheet.data.archived ? 'yes' : 'no'}</strong>{' '}
        Parent: <strong data-testid="sheet-parent">{settings.data?.parent ?? ''}</strong>{' '}
        <button
          type="button"
          data-testid="sheet-archive"
          disabled={archive.isPending}
          onClick={() => {
            clearActionErrors();
            archive.mutate();
          }}
        >
          Archive sheet
        </button>
      </form>
    )}
    {sheet.data && (
      <form onSubmit={submitClone}>
        <label>
          Clone to{' '}
          <input
            data-testid="sheet-clone-to"
            value={cloneTo}
            onChange={(e) => {
              setCloneTo(e.target.value);
              setCloneError('');
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="sheet-clone" disabled={makeClone.isPending}>
          Clone sheet
        </button>{' '}
        Cloned to: <strong data-testid="sheet-cloned-to">{clonedTo}</strong>
      </form>
    )}
    </>
  );
}

function isRealDate(iso: string): boolean {
  const d = new Date(`${iso}T00:00:00Z`);
  return !Number.isNaN(d.getTime()) && d.toISOString().slice(0, 10) === iso;
}

export const contribution = AppHeader.fill({ order: 10, Component: SheetPicker });
