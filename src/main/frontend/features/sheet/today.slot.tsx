import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { useSettings } from '../access/useAccess';
import { useArchiveSheet, useSetToday, useSheetArchived, useSheetToday } from './useSheet';

/**
 * The sheet's today, shown and changeable — every date on the sheet is reckoned from it — and
 * whether the sheet is archived, with the button a steward archives it by. Both share the sheet's
 * error, which each clears when it is taken.
 */
function SheetToday({ sheetId }: { sheetId: string }) {
  const today = useSheetToday(sheetId);
  const [date, setDate] = useState('');
  const save = useSetToday(sheetId);
  const submitOnce = useSubmitOnce(save);
  const archived = useSheetArchived(sheetId);
  const archive = useArchiveSheet(sheetId);
  const archiveOnce = useSubmitOnce(archive);
  // the parent sheet (not dated): its rates stand in for a grade with none in force here
  const parent = useSettings(sheetId).data?.parent ?? '';

  const submit = (e: FormEvent) => {
    e.preventDefault();
    archive.reset();
    submitOnce(date.trim());
  };

  return (
    <form data-testid="sheet-today-form" onSubmit={submit}>
      <span>
        Today: <strong data-testid="sheet-today">{today}</strong>
      </span>{' '}
      <label>
        Set today{' '}
        <input
          data-testid="sheet-today-input"
          placeholder="yyyy-mm-dd"
          value={date}
          onChange={(e) => {
            setDate(e.target.value);
            save.reset();
            archive.reset();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="sheet-today-save" disabled={save.isPending}>
        Set
      </button>{' '}
      <span>
        Archived: <strong data-testid="sheet-archived">{archived === undefined ? '' : archived ? 'yes' : 'no'}</strong>
      </span>{' '}
      <span>
        Parent: <strong data-testid="sheet-parent">{parent}</strong>
      </span>{' '}
      <button
        type="button"
        data-testid="sheet-archive"
        disabled={archive.isPending}
        onClick={() => {
          save.reset();
          archiveOnce(undefined);
        }}
      >
        Archive
      </button>
      {save.isError && (
        <p role="alert" data-testid="sheet-error">
          {archived ? 'The sheet is archived: nothing on it may change.' : 'Enter a date as yyyy-mm-dd.'}
        </p>
      )}
      {archive.isError && (
        <p role="alert" data-testid="sheet-error">
          {archived ? 'The sheet is already archived.' : 'Only a steward may archive the sheet.'}
        </p>
      )}
    </form>
  );
}

export const contribution = SheetView.fill({ order: 0, Component: SheetToday });
