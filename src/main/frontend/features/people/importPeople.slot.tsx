import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { useImportPeople } from './useImportPeople';

/**
 * The import box: one person per line as name,grade,terms,contact. Shows how many were added and
 * how many existing people were updated; the
 * count is cleared as soon as the button is pressed again, the error as soon as the box changes.
 */
function ImportPeople({ sheetId }: { sheetId: string }) {
  const importPeople = useImportPeople(sheetId);
  const submitOnce = useSubmitOnce(importPeople);
  const [text, setText] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitOnce(text);
  };

  return (
    <form data-testid="import-box" onSubmit={submit}>
      <label>
        Import people (name,grade,terms,contact per line; blank grade: the default grade){' '}
        <textarea
          data-testid="import-people"
          rows={4}
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            importPeople.reset();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="import-submit" disabled={importPeople.isPending}>
        Import people
      </button>
      {importPeople.isSuccess && (
        <>
          {' '}
          Added <strong data-testid="import-added">{importPeople.data.added}</strong>, updated{' '}
          <strong data-testid="import-updated">{importPeople.data.updated}</strong>
        </>
      )}
      {importPeople.isError && (
        <p role="alert" data-testid="import-error">
          Nothing was imported: every line needs a person the person form would accept, with no name, person or contact repeated.
        </p>
      )}
    </form>
  );
}

export const contribution = SheetView.fill({ order: 10.7, Component: ImportPeople });
