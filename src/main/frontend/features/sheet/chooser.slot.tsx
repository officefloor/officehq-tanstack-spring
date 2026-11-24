import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeTop } from '../../slots/defs/homeTop';
import { useSubmitOnce } from '../../api/once';
import { useCurrentUser } from '../session/session';
import { usePeople } from '../people/people';
import { useClaims } from '../claims/claims';
import { usePeriods } from '../periods/periods';
import { archiveSheet, cloneSheet, loadSheet, saveToday, sheetKey, useSheet, useSheetId } from './sheet';

// Choose a sheet by typing its id and loading it. Loading an id (again) re-reads everything kept
// for that sheet from the store; an id never loaded before starts an empty sheet.
function SheetChooser() {
  const [user] = useCurrentUser();
  const [, setSheetId] = useSheetId();
  const sheet = useSheet();
  const queryClient = useQueryClient();
  // The loaded id shows once the sheet's people, claims and periods are first on screen, so a
  // sheet that reads as loaded shows its rows.
  const loadedId = sheet.data?.id ?? '';
  const ready = [usePeople(loadedId), useClaims(loadedId), usePeriods(loadedId)].every((q) => q.data !== undefined);
  const [input, setInput] = useState('');
  const load = useMutation({
    mutationFn: (id: string) => loadSheet(id.trim(), user),
    onSuccess: async (loaded) => {
      queryClient.setQueryData(sheetKey(loaded.id), loaded);
      setSheetId(loaded.id);
      await queryClient.invalidateQueries({ queryKey: sheetKey(loaded.id) });
    },
  });

  const [todayInput, setTodayInput] = useState('');
  const today = useMutation({
    mutationFn: (date: string) => saveToday(sheet.data!.id, date.trim(), user),
    onSuccess: async (saved) => {
      queryClient.setQueryData(sheetKey(saved.id), saved);
      // Everything on the sheet that depends on the date is re-read under the sheet's key.
      await queryClient.invalidateQueries({ queryKey: sheetKey(saved.id) });
    },
  });

  // Archiving: a steward may; on an archived sheet every change is refused.
  const archive = useMutation({
    mutationFn: () => archiveSheet(sheet.data!.id, user),
    onSuccess: async (saved) => {
      queryClient.setQueryData(sheetKey(saved.id), saved);
      await queryClient.invalidateQueries({ queryKey: sheetKey(saved.id) });
    },
  });

  // Cloning: a steward copies the sheet to an id never used; the last clone made is shown.
  const [cloneTo, setCloneTo] = useState('');
  const clone = useMutation({
    mutationFn: (to: string) => cloneSheet(sheet.data!.id, to.trim(), user),
  });
  const cloneOnce = useSubmitOnce();

  const loadOnce = useSubmitOnce();
  const archiveOnce = useSubmitOnce();
  const todayOnce = useSubmitOnce();

  if (!user) return <></>;

  return (
    <section data-testid="sheet-chooser">
      <form
        onSubmit={(e) => {
          e.preventDefault();
          loadOnce(() => load.mutateAsync(input));
        }}
      >
        <label>
          Sheet{' '}
          <input
            data-testid="sheet-id-input"
            value={input}
            onChange={(e) => {
              setInput(e.target.value);
              load.reset();
              today.reset();
              archive.reset();
              clone.reset();
            }}
          />
        </label>{' '}
        <button
          type="submit"
          data-testid="sheet-load"
          disabled={load.isPending}
          onClick={() => {
            today.reset();
            archive.reset();
            clone.reset();
          }}
        >
          Load
        </button>
        {(load.isError || today.isError || archive.isError || clone.isError) && (
          <span data-testid="sheet-error" role="alert">
            {clone.isError
              ? 'The sheet cannot be cloned to that id.'
              : archive.isError
              ? 'The sheet cannot be archived.'
              : today.isError
                ? 'That date cannot be set as today.'
                : 'That sheet id cannot be loaded.'}
          </span>
        )}
      </form>
      {sheet.data && (
        <>
          <p>
            Sheet: <strong data-testid="sheet-current-id">{ready ? sheet.data.id : ''}</strong> — today{' '}
            <strong data-testid="sheet-today">{sheet.data.today}</strong> — archived{' '}
            <strong data-testid="sheet-archived">{sheet.data.archived ? 'yes' : 'no'}</strong> — parent{' '}
            <strong data-testid="sheet-parent">{sheet.data.parent ?? ''}</strong>{' '}
            <button
              type="button"
              data-testid="sheet-archive"
              disabled={archive.isPending}
              onClick={() =>
                archiveOnce(() => {
                  load.reset();
                  today.reset();
                  archive.reset();
                  clone.reset();
                  return archive.mutateAsync();
                })
              }
            >
              Archive
            </button>
          </p>
          <form
            onSubmit={(e) => {
              e.preventDefault();
              todayOnce(() => {
                load.reset();
                today.reset();
                archive.reset();
                clone.reset();
                return today.mutateAsync(todayInput);
              });
            }}
          >
            <label>
              Today{' '}
              <input
                data-testid="sheet-today-input"
                type="date"
                value={todayInput}
                onChange={(e) => {
                  setTodayInput(e.target.value);
                  today.reset();
                  archive.reset();
                  clone.reset();
                }}
              />
            </label>{' '}
            <button type="submit" data-testid="sheet-today-save" disabled={today.isPending}>
              Set today
            </button>
          </form>
          <form
            onSubmit={(e) => {
              e.preventDefault();
              cloneOnce(() => {
                load.reset();
                today.reset();
                archive.reset();
                clone.reset();
                return clone.mutateAsync(cloneTo);
              });
            }}
          >
            <label>
              Clone to{' '}
              <input
                data-testid="sheet-clone-to"
                value={cloneTo}
                onChange={(e) => {
                  setCloneTo(e.target.value);
                  clone.reset();
                }}
              />
            </label>{' '}
            <button type="submit" data-testid="sheet-clone" disabled={clone.isPending}>
              Clone
            </button>{' '}
            last clone made: <strong data-testid="sheet-cloned-to">{clone.data?.to ?? ''}</strong>
          </form>
        </>
      )}
    </section>
  );
}

export const contribution = HomeTop.fill({ order: 10, Component: SheetChooser });
