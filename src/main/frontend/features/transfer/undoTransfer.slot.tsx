import { HttpError } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { usePersonRowAction } from '../people/usePersonRowAction';
import { useUndoTransfer } from './useUndoTransfer';

function UndoTransferHead() {
  return <th>Undo transfer</th>;
}

/**
 * Undoes the transfer that brought the person here, on the sheet-today they arrived: they go back
 * to the sheet they came from and leave this list. A refused undo (not a steward, a later day, or a
 * person who did not arrive by transfer) shows the person's error, which the next press clears.
 */
function PersonUndoTransfer({ sheetId, personId }: { sheetId: string; personId: number }) {
  const undo = useUndoTransfer(sheetId, personId);
  const undoOnce = useSubmitOnce(undo);
  const touchRow = usePersonRowAction(sheetId, personId, undo.reset);
  return (
    <td data-testid="person-transfer-undoing">
      <button
        type="button"
        data-testid="person-transfer-undo"
        disabled={undo.isPending}
        onClick={() => {
          touchRow();
          undoOnce(undefined);
        }}
      >
        Undo transfer
      </button>
      {undo.isError && (
        <p role="alert" data-testid="person-error">
          {undo.error instanceof HttpError && undo.error.status === 403
            ? 'Only a steward may undo a transfer.'
            : 'The transfer could not be undone: only on the day the person arrived by it.'}
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 97, Component: UndoTransferHead }),
  PersonRow.fill({ order: 97, Component: PersonUndoTransfer }),
];
