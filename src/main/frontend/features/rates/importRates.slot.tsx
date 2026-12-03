import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { useImportRates } from './useImportRates';

/**
 * The rate import box: one rate per line as grade,rate,from,to. Shows how many were set; the
 * count is cleared as soon as the button is pressed again, the error as soon as the box changes.
 */
function ImportRates({ sheetId }: { sheetId: string }) {
  const importRates = useImportRates(sheetId);
  const submitOnce = useSubmitOnce(importRates);
  const [text, setText] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitOnce(text);
  };

  return (
    <form data-testid="import-rates-box" onSubmit={submit}>
      <label>
        Import rates (grade,rate,from,to per line){' '}
        <textarea
          data-testid="import-rates"
          rows={4}
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            importRates.reset();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="import-rates-submit" disabled={importRates.isPending}>
        Import rates
      </button>
      {importRates.isSuccess && (
        <>
          {' '}
          Set <strong data-testid="import-rates-set">{importRates.data.set}</strong>
        </>
      )}
      {importRates.isError && (
        <p role="alert" data-testid="import-rates-error">
          Nothing was set: every line needs a grade, a rate and dates the rate form would accept.
        </p>
      )}
    </form>
  );
}

export const contribution = SheetView.fill({ order: 5.5, Component: ImportRates });
