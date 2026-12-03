import { useState } from 'react';
import { HttpError } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { useBulkRetire } from './usePeople';
import { clearPersonSelection, usePersonSelection } from './usePersonSelection';

/**
 * Retires every selected person from a date (blank: the sheet's today) with one button, each in
 * list order exactly as the row's retire would, and shows how many were retired. The count is
 * cleared as soon as the button is pressed again; a refusal shows the error, which the next press
 * or a change of the date clears.
 */
function BulkRetire({ sheetId }: { sheetId: string }) {
  const selection = usePersonSelection(sheetId);
  const bulk = useBulkRetire(sheetId);
  const retireOnce = useSubmitOnce(bulk);
  const [date, setDate] = useState('');
  return (
    <section data-testid="bulk-retire-bar">
      <input
        data-testid="bulk-retire-date"
        placeholder="from yyyy-mm-dd"
        value={date}
        onChange={(e) => {
          setDate(e.target.value);
          bulk.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="bulk-retire"
        disabled={bulk.isPending}
        onClick={() =>
          retireOnce(
            { personIds: [...selection], date: date.trim() },
            { onSuccess: () => clearPersonSelection(sheetId) },
          )
        }
      >
        Retire selected ({selection.size})
      </button>
      {bulk.isSuccess && (
        <>
          {' '}
          Retired <strong data-testid="bulk-retired">{bulk.data.retired}</strong>
        </>
      )}
      {bulk.isError && (
        <p role="alert" data-testid="person-error">
          {bulk.error instanceof HttpError && bulk.error.status === 400
            ? 'Enter the retirement date as yyyy-mm-dd, or leave it blank for today.'
            : 'The selected people could not be retired.'}
        </p>
      )}
    </section>
  );
}

export const contribution = SheetView.fill({ order: 10.55, Component: BulkRetire });
