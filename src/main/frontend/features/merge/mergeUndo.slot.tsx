import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import type { Person } from '../people/people';
import { useRowError } from '../people/rowError';

function MergeUndoHead() {
  return <th>Undo merge</th>;
}

/** Undo the last merge into the person (a steward, on the sheet-today it was made): the merged
 *  person is back at the end of the list with the claims and aliases that came from them. */
function PersonMergeUndo({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const { error, setError, act } = useRowError(person.id);
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const undo = useMutation({
    mutationFn: () =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/merge-undo`, { user }),
    onSuccess: async () => {
      // The merged person comes back with their claims and aliases: the sheet is re-read.
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
    onError: () => setError('That merge could not be undone.'),
  });

  return (
    <td>
      <button
        type="button"
        data-testid="person-merge-undo"
        disabled={undo.isPending}
        onClick={() => {
          act();
          once(() => undo.mutateAsync());
        }}
      >
        Undo merge
      </button>
      {error && (
        <span role="alert" data-testid="person-error">
          {error}
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 95.5, Component: MergeUndoHead }),
  PersonRow.fill({ order: 95.5, Component: PersonMergeUndo }),
];
