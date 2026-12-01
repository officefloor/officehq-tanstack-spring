import { PersonRow } from '../../slots/defs/personRow';
import { useRowAction } from './rowAction';
import { useUndoMerge } from './people';

/** The button that undoes the last merge into this person: the action of the steward who made it,
 *  on the same sheet-today. The merged person is back at the end of the list with the claims that
 *  came from them and their own aliases. Anyone else, a later day, or a person with no merge to undo
 *  is refused with the row's error. */
function PersonMergeUndo({ sheet, personId }: { sheet: string; personId: number }) {
  const undo = useUndoMerge(sheet, personId);
  const acted = useRowAction(personId, () => undo.reset());
  return (
    <td>
      <button
        type="button"
        data-testid="person-merge-undo"
        disabled={undo.isPending}
        onClick={() => {
          acted();
          undo.mutate();
        }}
      >
        Undo merge
      </button>
      {undo.isError && <p data-testid="person-error">Could not undo the merge.</p>}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 46.5, Component: PersonMergeUndo });
