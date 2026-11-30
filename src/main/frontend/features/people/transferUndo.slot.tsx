import { PersonRow } from '../../slots/defs/personRow';
import { useRowAction } from './rowAction';
import { useUndoTransfer } from './people';

/** The button that undoes the transfer that brought this person here: a steward's action, on the
 *  same sheet-today they arrived. The person goes back to the sheet they came from. Anyone else, a
 *  later day, or a person who did not arrive by transfer is refused with the row's error. */
function PersonTransferUndo({ sheet, personId }: { sheet: string; personId: number }) {
  const undo = useUndoTransfer(sheet, personId);
  const acted = useRowAction(personId, () => undo.reset());
  return (
    <td>
      <button
        type="button"
        data-testid="person-transfer-undo"
        disabled={undo.isPending}
        onClick={() => {
          acted();
          undo.mutate();
        }}
      >
        Undo transfer
      </button>
      {undo.isError && <p data-testid="person-error">Could not undo the transfer.</p>}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 49, Component: PersonTransferUndo });
