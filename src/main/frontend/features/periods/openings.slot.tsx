import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { useImportOpenings } from './useImportOpenings';

/**
 * The opening balance box: one line per name,period,amount. Shows how many lines went through; the
 * count is cleared as soon as the button is pressed again, the error as soon as the box changes.
 */
function ImportOpenings({ sheetId }: { sheetId: string }) {
  const importOpenings = useImportOpenings(sheetId);
  const submitOnce = useSubmitOnce(importOpenings);
  const [text, setText] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitOnce(text);
  };

  return (
    <form data-testid="opening-import-box" onSubmit={submit}>
      <label>
        Opening balances (name,period,amount per line){' '}
        <textarea
          data-testid="opening-import"
          rows={4}
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            importOpenings.reset();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="opening-import-submit" disabled={importOpenings.isPending}>
        Paste opening balances
      </button>
      {importOpenings.isSuccess && (
        <>
          {' '}
          Added <strong data-testid="opening-import-done">{importOpenings.data.done}</strong>
        </>
      )}
      {importOpenings.isError && (
        <p role="alert" data-testid="opening-error">
          Nothing was added: every line needs a person on the sheet (by name or alias), a period on the sheet and an
          amount of two decimals, 0.00 or more.
        </p>
      )}
    </form>
  );
}

export const contribution = SheetView.fill({ order: 6.5, Component: ImportOpenings });
