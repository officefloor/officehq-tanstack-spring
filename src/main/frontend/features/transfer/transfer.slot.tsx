import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import type { Person } from '../people/people';
import { useRowError } from '../people/rowError';

function TransferHead() {
  return <th>Transfer</th>;
}

/** The control that transfers the person to another sheet by its id (a steward only): the person
 *  leaves this sheet and arrives on the other with their grades, terms, contact, aliases and claims. */
function PersonTransfer({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const [to, setTo] = useState('');
  const { error, setError, act } = useRowError(person.id);
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const transfer = useMutation({
    mutationFn: (toSheet: string) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/transfer`, {
        user,
        toSheet,
      }),
    onSuccess: async () => {
      setTo('');
      // The person leaves with their claims, patron links and pool shares: the sheet is re-read.
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
    onError: () => setError('That person could not be transferred.'),
  });

  return (
    <td>
      <input
        type="text"
        data-testid="person-transfer-to"
        placeholder="Sheet id"
        value={to}
        onChange={(e) => {
          setError('');
          setTo(e.target.value);
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-transfer"
        disabled={transfer.isPending}
        onClick={() => {
          act();
          const target = to.trim();
          if (target === '') {
            setError('Enter the sheet to transfer to.');
            return;
          }
          once(() => transfer.mutateAsync(target));
        }}
      >
        Transfer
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
  PeopleHead.fill({ order: 96, Component: TransferHead }),
  PersonRow.fill({ order: 96, Component: PersonTransfer }),
];
