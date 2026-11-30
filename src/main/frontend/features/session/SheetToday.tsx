import { useState } from 'react';
import { useSettings } from '../access/access';
import { type SheetView, useArchiveSheet, useCloneSheet, useSetSheetToday } from './session';
import { Fig } from '../locale/Fig';

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

/** The open sheet's today and the form to change it, whether it is archived with the button
 *  to archive it, and the entry and button that clone it to another id (showing the last clone
 *  made). All share the sheet's one error element. */
export function SheetToday({ view }: { view: SheetView }) {
  const save = useSetSheetToday();
  const settings = useSettings(view.id);
  const archive = useArchiveSheet();
  const [input, setInput] = useState('');
  const [invalid, setInvalid] = useState(false);
  const clone = useCloneSheet();
  const [cloneTo, setCloneTo] = useState('');
  const [cloneBlank, setCloneBlank] = useState(false);
  const [clonedTo, setClonedTo] = useState('');
  const clearClone = () => {
    clone.reset();
    setCloneBlank(false);
  };
  return (
    <form
      data-testid="sheet-today-form"
      onSubmit={(e) => {
        e.preventDefault();
        save.reset();
        archive.reset();
        clearClone();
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
            clearClone();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="sheet-today-save" disabled={save.isPending}>
        Save
      </button>
      Parent: <strong data-testid="sheet-parent">{settings.data?.parent ?? ''}</strong>{' '}
      Archived: <strong data-testid="sheet-archived"><Fig>{view.archived ? 'yes' : 'no'}</Fig></strong>{' '}
      <button
        type="button"
        data-testid="sheet-archive"
        disabled={archive.isPending}
        onClick={() => {
          save.reset();
          archive.reset();
          clearClone();
          setInvalid(false);
          archive.mutate();
        }}
      >
        Archive sheet
      </button>{' '}
      <label>
        Clone to{' '}
        <input
          data-testid="sheet-clone-to"
          placeholder="Sheet id…"
          value={cloneTo}
          onChange={(e) => {
            setCloneTo(e.target.value);
            setInvalid(false);
            save.reset();
            archive.reset();
            clearClone();
          }}
        />
      </label>{' '}
      <button
        type="button"
        data-testid="sheet-clone"
        disabled={clone.isPending}
        onClick={() => {
          save.reset();
          archive.reset();
          clearClone();
          setInvalid(false);
          setClonedTo('');
          const to = cloneTo.trim();
          if (to === '') {
            setCloneBlank(true);
            return;
          }
          clone.mutate(to, { onSuccess: (made) => setClonedTo(made.to) });
        }}
      >
        Clone sheet
      </button>{' '}
      Cloned to: <strong data-testid="sheet-cloned-to">{clonedTo}</strong>
      {(invalid || save.isError) && <p data-testid="sheet-error">Could not change the sheet's today.</p>}
      {archive.isError && !invalid && !save.isError && <p data-testid="sheet-error">Could not archive the sheet.</p>}
      {(cloneBlank || clone.isError) && !invalid && !save.isError && !archive.isError && (
        <p data-testid="sheet-error">
          {cloneBlank ? 'Give the id of the sheet to clone to.' : 'Could not clone the sheet.'}
        </p>
      )}
    </form>
  );
}
