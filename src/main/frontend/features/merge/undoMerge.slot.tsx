import { HttpError } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { usePersonRowAction } from '../people/usePersonRowAction';
import { useUndoMerge } from './useUndoMerge';

function UndoMergeHead() {
  return <th>Undo merge</th>;
}

/**
 * Undoes the last merge into the person, on the sheet-today it was made, by whoever made it: the
 * merged person is back at the end of the list. A refused undo (someone else, a later day, or no
 * merge to undo) shows the person's error, which the next press clears.
 */
function PersonUndoMerge({ sheetId, personId }: { sheetId: string; personId: number }) {
  const undo = useUndoMerge(sheetId, personId);
  const undoOnce = useSubmitOnce(undo);
  const touchRow = usePersonRowAction(sheetId, personId, undo.reset);
  return (
    <td data-testid="person-merge-undoing">
      <button
        type="button"
        data-testid="person-merge-undo"
        disabled={undo.isPending}
        onClick={() => {
          touchRow();
          undoOnce(undefined);
        }}
      >
        Undo merge
      </button>
      {undo.isError && (
        <p role="alert" data-testid="person-error">
          {undo.error instanceof HttpError && undo.error.status === 403
            ? 'Only the steward who made the merge may undo it.'
            : 'There is no merge into this person to undo today.'}
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 95.5, Component: UndoMergeHead }),
  PersonRow.fill({ order: 95.5, Component: PersonUndoMerge }),
];
