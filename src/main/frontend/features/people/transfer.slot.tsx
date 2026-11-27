import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { postJson } from '../../api/http';
import { useRowAction } from '../../query/rowAction';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import type { Person } from './people';

// Transfer: a steward transfers a person to another sheet by its id. The person arrives there with
// their grades, terms, contact, aliases and claims, and leaves this sheet's list; anyone else, a
// retired person, this sheet's own id, or a name, alias or contact already on the other sheet, is
// refused with the row's error.

function TransferHead() {
  return <th>Transfer</th>;
}

function PersonTransfer({ person }: { person: Person }) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [to, setTo] = useState('');
  const transfer = useMutation({
    mutationFn: (toSheet: string) =>
      postJson<void>(`/api/sheets/${encodeURIComponent(sheet)}/people/${person.id}/transfer`, {
        toSheet,
        by: user,
      }),
    onSuccess: async () => {
      setTo('');
      // the person, their claims, patrons, pools and every total leave with the transfer
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const run = useRowAction(`person-${person.id}`, transfer);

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
      <button type="button" data-testid="person-transfer" disabled={transfer.isPending} onClick={() => run(to)}>
        Transfer
      </button>
      {transfer.isError && (
        <span data-testid="person-error">
          The person could not be transferred (only a steward transfers, to another sheet, not a retired person,
          and not when the name, an alias or the contact is already there).
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 56, Component: TransferHead }),
  PersonColumns.fill({ order: 56, Component: PersonTransfer }),
];
