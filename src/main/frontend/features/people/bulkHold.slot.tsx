import { useState, type ChangeEvent } from 'react';
import { HttpError } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { useBulkHold } from './usePeople';
import { clearPersonSelection, usePersonSelection } from './usePersonSelection';

/**
 * Holds every selected person from a date (blank: the sheet's today) to an optional to-date with
 * one button, each in list order exactly as the row's hold would, and shows how many were held.
 * The count is cleared as soon as the button is pressed again; a refusal shows the error, which
 * the next press or a change of either date clears.
 */
function BulkHold({ sheetId }: { sheetId: string }) {
  const selection = usePersonSelection(sheetId);
  const bulk = useBulkHold(sheetId);
  const holdOnce = useSubmitOnce(bulk);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const field = (set: (v: string) => void) => (e: ChangeEvent<HTMLInputElement>) => {
    set(e.target.value);
    bulk.reset();
  };
  return (
    <section data-testid="bulk-hold-bar">
      <input data-testid="bulk-hold-from" placeholder="from yyyy-mm-dd" value={from} onChange={field(setFrom)} />{' '}
      <input data-testid="bulk-hold-to" placeholder="to yyyy-mm-dd" value={to} onChange={field(setTo)} />{' '}
      <button
        type="button"
        data-testid="bulk-hold"
        disabled={bulk.isPending}
        onClick={() =>
          holdOnce(
            { personIds: [...selection], from: from.trim(), to: to.trim() },
            { onSuccess: () => clearPersonSelection(sheetId) },
          )
        }
      >
        Hold selected ({selection.size})
      </button>
      {bulk.isSuccess && (
        <>
          {' '}
          Held <strong data-testid="bulk-held">{bulk.data.held}</strong>
        </>
      )}
      {bulk.isError && (
        <p role="alert" data-testid="person-error">
          {bulk.error instanceof HttpError && bulk.error.status === 400
            ? 'Enter hold dates as yyyy-mm-dd, the to-date not before the from-date.'
            : 'The selected people could not be put on hold.'}
        </p>
      )}
    </section>
  );
}

export const contribution = SheetView.fill({ order: 10.56, Component: BulkHold });
