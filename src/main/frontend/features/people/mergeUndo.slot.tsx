import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { usePersonRowAction } from './usePersonRowAction';
import type { PersonView } from './usePeople';

function MergeUndoHead() {
  return <th>Undo merge</th>;
}

// The button that undoes the last merge into this person. Only the steward who made it may, and only
// on the sheet-today it was made; the server refuses anyone else, another day, and a person with no
// merge to undo. The merged person comes back to the end of the list with the claims that came from
// them and their own aliases, so every query of the sheet is re-read.
function PersonMergeUndo({ sheetId, user, person }: { sheetId: string; user: string; person: PersonView }) {
  const queryClient = useQueryClient();

  const undo = useSingleFlightMutation({
    mutationFn: () =>
      postJson<PersonView>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/merge-undo`, { user }),
    onSuccess: async () => {
      await queryClient.invalidateQueries();
    },
  });

  const announce = usePersonRowAction(person.id, undo.reset);

  return (
    <td>
      <button
        type="button"
        data-testid="person-merge-undo"
        disabled={undo.isPending}
        onClick={() => {
          announce();
          undo.reset();
          undo.mutate();
        }}
      >
        Undo merge
      </button>
      {undo.isError && (
        <p role="alert" data-testid="person-error">
          The last merge into this person could not be undone.
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 58.5, Component: MergeUndoHead }),
  PersonCells.fill({ order: 58.5, Component: PersonMergeUndo }),
];
