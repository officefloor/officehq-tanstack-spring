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
// alias or contact already on the other sheet, is refused with the row's error.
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

  return (
    <td>
      <input
        data-testid="person-transfer-to"
        placeholder="Sheet id"
        value={to}
        onChange={(e) => {
          setTo(e.target.value);
          transfer.reset();
        }}
      />
      <button
        type="button"
        data-testid="person-transfer"
        disabled={transfer.isPending}
        onClick={() =>
          once(() => {
            transfer.reset();
            rowActionTaken();
            return transfer.mutateAsync(to.trim());
          })
        }
      >
        Transfer
      </button>
      {transfer.isError && (
        <span data-testid="person-error" role="alert">
          {' '}Only a steward may transfer a person who is not retired, to another sheet holding none of their names or
          contact.
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 40, Component: TransferHead }),
  PersonCells.fill({ order: 40, Component: PersonTransfer }),
];
