import { useState } from 'react';
import { useSettings } from '../access/access';
import { type SheetView, useArchiveSheet, useSetSheetToday } from './session';

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

/** The open sheet's today and the form to change it, and whether it is archived with the button
 *  to archive it. The two share the sheet's one error element. */
export function SheetToday({ view }: { view: SheetView }) {
  const save = useSetSheetToday();
  const settings = useSettings(view.id);
  const archive = useArchiveSheet();
  const [input, setInput] = useState('');
  const [invalid, setInvalid] = useState(false);
  return (
    <form
      data-testid="sheet-today-form"
      onSubmit={(e) => {
        e.preventDefault();
        save.reset();
        archive.reset();
        const date = input.trim();
        if (!ISO_DATE.test(date)) {
          setInvalid(true);
          return;
        }
        setInvalid(false);
        save.mutate(date);
      }}
    >
      Today: <strong data-testid="sheet-today">{view.today}</strong>{' '}
      <label>
        Set today{' '}
        <input
          data-testid="sheet-today-input"
          placeholder="YYYY-MM-DD"
          value={input}
          onChange={(e) => {
            setInput(e.target.value);
            setInvalid(false);
            save.reset();
            archive.reset();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="sheet-today-save" disabled={save.isPending}>
        Save
      </button>
      Parent: <strong data-testid="sheet-parent">{settings.data?.parent ?? ''}</strong>{' '}
      Archived: <strong data-testid="sheet-archived">{view.archived ? 'yes' : 'no'}</strong>{' '}
      <button
        type="button"
        data-testid="sheet-archive"
        disabled={archive.isPending}
        onClick={() => {
          save.reset();
          archive.reset();
          setInvalid(false);
          archive.mutate();
        }}
      >
        Archive sheet
      </button>
      {(invalid || save.isError) && <p data-testid="sheet-error">Could not change the sheet's today.</p>}
      {archive.isError && !invalid && !save.isError && <p data-testid="sheet-error">Could not archive the sheet.</p>}
    </form>
  );
}
