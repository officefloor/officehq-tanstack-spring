import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { usePersonRowAction } from './usePersonRowAction';
import type { PersonView } from './usePeople';

function TransferHead() {
  return <th>Transfer</th>;
}

// The id of another sheet, and the button that transfers the person there. Only a steward may
// transfer; the server refuses anyone else, a retired person and this sheet's own id. A person known
// there by name or alias is merged into the person of the other sheet who has it. The person leaves this sheet entirely, so
// every query of the sheet is re-read.
function PersonTransfer({ sheetId, user, person }: { sheetId: string; user: string; person: PersonView }) {
  const [to, setTo] = useState('');
  const queryClient = useQueryClient();

  const transfer = useSingleFlightMutation({
    mutationFn: (toSheet: string) =>
      postJson<unknown>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/transfer`, {
        toSheet,
        user,
      }),
    onSuccess: async () => {
      setTo('');
      await queryClient.invalidateQueries();
    },
  });

  const announce = usePersonRowAction(person.id, transfer.reset);

  return (
    <td>
      <input
        data-testid="person-transfer-to"
        aria-label="Transfer to sheet"
        placeholder="Sheet id"
        value={to}
        onChange={(e) => {
          setTo(e.target.value);
          transfer.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-transfer"
        disabled={transfer.isPending}
        onClick={() => {
          announce();
          transfer.reset();
          transfer.mutate(to);
        }}
      >
        Transfer
      </button>
      {transfer.isError && (
        <p role="alert" data-testid="person-error">
          The person could not be transferred.
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 59, Component: TransferHead }),
  PersonCells.fill({ order: 59, Component: PersonTransfer }),
];
