import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { usePersonRowAction } from './rowAction';

function TransferHead() {
  return <th>Transfer</th>;
}

// A steward transfers the person to another sheet by its id: they arrive there with their grades, terms, contact,
// aliases and claims, and leave this sheet's list. Anyone else, a retired person, this sheet's own id, or a name,
// alias used elsewhere in the other sheet's tree, or a contact already on the other sheet, is refused with the row's error.
// A name or alias already on the other sheet merges them there into the person holding it, as a merge does.
function PersonTransfer({ sheet, personId }: { sheet: string; personId: number }) {
  const qc = useQueryClient();
  const [to, setTo] = useState('');
  const once = useSubmitOnce();
  const transfer = useMutation({
    mutationFn: (toSheet: string) =>
      postJson<void>(`/api/sheets/${encodeURIComponent(sheet)}/people/${personId}/transfer`, { toSheet }),
    onSuccess: async () => {
      setTo('');
      // the person leaves with their claims, patron links, pool memberships and watches: re-read the whole sheet
      await qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const rowActionTaken = usePersonRowAction(sheet, personId, transfer.reset);
  // A steward undoes the transfer that brought the person here, on the same sheet-today they arrived: they are
  // transferred back to the sheet they came from. Anyone else, any later day, or a person who did not arrive by
  // transfer is refused with the row's error.
  const undo = useMutation({
    mutationFn: () =>
      postJson<void>(`/api/sheets/${encodeURIComponent(sheet)}/people/${personId}/transfer-undo`, {}),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const undoActionTaken = usePersonRowAction(sheet, personId, undo.reset);

  return (
    <td>
      <input
        data-testid="person-transfer-to"
        placeholder="Sheet id"
        value={to}
        onChange={(e) => {
          setTo(e.target.value);
          transfer.reset();
          undo.reset();
        }}
      />
      <button
        type="button"
        data-testid="person-transfer"
        disabled={transfer.isPending}
        onClick={() =>
          once(() => {
            transfer.reset();
            undo.reset();
            rowActionTaken();
            return transfer.mutateAsync(to.trim());
          })
        }
      >
        Transfer
      </button>
      <button
        type="button"
        data-testid="person-transfer-undo"
        disabled={undo.isPending}
        onClick={() =>
          once(() => {
            undo.reset();
            undoActionTaken();
            return undo.mutateAsync();
          })
        }
      >
        Undo transfer
      </button>
      {undo.isError && (
        <span data-testid="person-error" role="alert">
          {' '}Only a steward may undo the transfer that brought this person here, on the same day they arrived.
        </span>
      )}
      {transfer.isError && (
        <span data-testid="person-error" role="alert">
          {' '}Only a steward may transfer a person who is not retired, to another sheet where none of their names is
          used elsewhere in its tree, and where their names match at most one person (not retired) or their contact is
          not already held.
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 40, Component: TransferHead }),
  PersonCells.fill({ order: 40, Component: PersonTransfer }),
];
