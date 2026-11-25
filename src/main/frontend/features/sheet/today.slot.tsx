import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson, putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useSheet } from './useSheet';
import type { SheetView } from './useSheet';

/**
 * The sheet's today: shown, and changeable. It starts as the real date. Beside it, whether the
 * sheet is archived, and the steward's button to archive it; and the steward's entry and button to
 * clone the sheet to another (empty) id. They share the sheet's error.
 */
function SheetToday({ sheetId, user }: { sheetId: string; user: string }) {
  const sheet = useSheet(sheetId);
  const [date, setDate] = useState('');
  const queryClient = useQueryClient();
  const reread = async () => {
    // A new today (or archiving) can change everything on the sheet that depends on it.
    await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
  };
  const [save, submit] = useSubmitOnce({
    mutationFn: (today: string) =>
      putJson<SheetView>(`/api/sheets/${encodeURIComponent(sheetId)}/today`, { today, user }),
    onSuccess: reread,
  });
  const [archive, submitArchive] = useSubmitOnce({
    mutationFn: () => postJson<SheetView>(`/api/sheets/${encodeURIComponent(sheetId)}/archive`, { user }),
    onSuccess: reread,
  });

  const [cloneTo, setCloneTo] = useState('');
  const [cloned, submitClone] = useSubmitOnce({
    mutationFn: (to: string) =>
      postJson<SheetView>(`/api/sheets/${encodeURIComponent(sheetId)}/clone`, { to, user }),
  });

  const refusedArchived = (e: Error | null) => e instanceof HttpError && e.status === 409;

  return (
    <form
      data-testid="sheet-today-form"
      onSubmit={(e) => {
        e.preventDefault();
        archive.reset();
        cloned.reset();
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
          archive.reset();
          cloned.reset();
        }}
      />{' '}
      <button type="submit" data-testid="sheet-today-save" disabled={save.isPending}>
        Set today
      </button>{' '}
      Archived: <strong data-testid="sheet-archived">{sheet.data ? (sheet.data.archived ? 'yes' : 'no') : ''}</strong>{' '}
      Parent: <strong data-testid="sheet-parent">{sheet.data?.parent ?? ''}</strong>{' '}
      <button
        type="button"
        data-testid="sheet-archive"
        disabled={archive.isPending}
        onClick={() => {
          save.reset();
          cloned.reset();
          submitArchive(undefined);
        }}
      >
        Archive sheet
      </button>
      <br />
      Clone to:{' '}
      <input
        type="text"
        data-testid="sheet-clone-to"
        value={cloneTo}
        onChange={(e) => {
          setCloneTo(e.target.value);
          cloned.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="sheet-clone"
        disabled={cloned.isPending}
        onClick={() => {
          save.reset();
          archive.reset();
          submitClone(cloneTo.trim());
        }}
      >
        Clone sheet
      </button>{' '}
      Cloned to: <strong data-testid="sheet-cloned-to">{cloned.data?.id ?? ''}</strong>
      {save.isError && (
        <p role="alert" data-testid="sheet-error">
          {refusedArchived(save.error) ? 'The sheet is archived: it may not be changed.' : 'Today must be a date.'}
        </p>
      )}
      {archive.isError && (
        <p role="alert" data-testid="sheet-error">
          {refusedArchived(archive.error)
            ? 'The sheet is already archived.'
            : 'Only a steward may archive the sheet.'}
        </p>
      )}
      {cloned.isError && (
        <p role="alert" data-testid="sheet-error">
          {cloned.error instanceof HttpError && cloned.error.status === 409
            ? 'That sheet has been used: a sheet is cloned only to an empty one.'
            : cloned.error instanceof HttpError && cloned.error.status === 403
              ? 'Only a steward may clone the sheet.'
              : 'Enter the id of the sheet to clone to.'}
        </p>
      )}
    </form>
  );
}

export const contribution = SheetBody.fill({ order: 0, Component: SheetToday });
