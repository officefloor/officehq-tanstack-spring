import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { useRowAction } from './useRowAction';
import type { Person } from './usePeople';

/**
 * The entry of another sheet's id and the button that transfer this person there (a steward only).
 * The person, with their claims, leaves this sheet entirely, so the whole sheet is read again. A
 * person whose name or alias is already on the other sheet is merged into that person there. A
 * refused transfer (not a steward, a retired person, this sheet's own id, or a contact already on
 * the other sheet) shows the person's error, which goes as soon as the entry is
 * changed or the next action on the row is taken.
 */
function PersonTransfer({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const [toSheet, setToSheet] = useState('');
  const queryClient = useQueryClient();
  const [transfer, submit] = useSubmitOnce({
    mutationFn: (body: { toSheetId: string; user: string }) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/transfer`, body),
    onSuccess: async () => {
      setToSheet('');
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
  const taken = useRowAction(person.id, transfer.reset);

  return (
    <td>
      <input
        data-testid="person-transfer-to"
        aria-label="Transfer to sheet"
        placeholder="Sheet id"
        value={toSheet}
        onChange={(e) => {
          setToSheet(e.target.value);
          transfer.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-transfer"
        disabled={transfer.isPending}
        onClick={() => {
          taken();
          submit({ toSheetId: toSheet.trim(), user });
        }}
      >
        Transfer
      </button>
      {transfer.isError && (
        <span role="alert" data-testid="person-error"> The person could not be transferred.</span>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 75, Component: () => <th>Transfer</th> }),
  PersonCells.fill({ order: 75, Component: PersonTransfer }),
];
