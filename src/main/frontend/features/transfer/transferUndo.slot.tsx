import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import type { Person } from '../people/people';
import { useRowError } from '../people/rowError';

function TransferUndoHead() {
  return <th>Undo transfer</th>;
}

/** Undo the transfer that brought the person to this sheet (a steward, on the day they arrived):
 *  the person goes back to the sheet they came from. */
function PersonTransferUndo({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const { error, setError, act } = useRowError(person.id);
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const undo = useMutation({
    mutationFn: () =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/transfer-undo`, { user }),
    onSuccess: async () => {
      // The person leaves with their claims: the sheet is re-read.
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
    onError: () => setError('That transfer could not be undone.'),
  });

  return (
    <td>
      <button
        type="button"
        data-testid="person-transfer-undo"
        disabled={undo.isPending}
        onClick={() => {
          act();
          once(() => undo.mutateAsync());
        }}
      >
        Undo transfer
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
  PeopleHead.fill({ order: 97, Component: TransferUndoHead }),
  PersonRow.fill({ order: 97, Component: PersonTransferUndo }),
];
