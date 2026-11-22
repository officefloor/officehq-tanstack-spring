import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { peoplePath } from '../people/people';
import type { Person } from '../people/people';
import { usePersonError } from '../people/personError';
import { sheetKey } from '../session/session';

/**
 * Transferring a person to another sheet: the other sheet's id and the button that transfers. The
 * person, with their claims, leaves this sheet, so every figure on both sheets is re-read once it is
 * done. Only a steward may transfer, and never a retired person or to this sheet's own id.
 */
function TransferCell({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const queryClient = useQueryClient();
  const [to, setTo] = useState('');
  const [error, setError] = usePersonError(sheet, person.id);
  const once = useSubmitOnce();

  const transfer = useMutation({
    onSettled: once.release,
    mutationFn: (target: string) =>
      postJson<void>(`${peoplePath(sheet)}/${person.id}/transfer`, { user, to: target }),
    onSuccess: async (_data, target) => {
      setTo('');
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: sheetKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: sheetKey(target) }),
      ]);
    },
    onError: () => setError('This person could not be transferred.'),
  });

  const press = () => {
    setError('');
    const target = to.trim();
    if (target === '') {
      setError('Type the id of the sheet to transfer to.');
      return;
    }
    if (!once.take()) return;
    transfer.mutate(target);
  };

  return (
    <td>
      <input
        data-testid="person-transfer-to"
        placeholder="Sheet id"
        value={to}
        onChange={(e) => {
          setTo(e.target.value);
          setError('');
        }}
      />{' '}
      <button type="button" data-testid="person-transfer" disabled={transfer.isPending} onClick={press}>
        Transfer
      </button>
      {error && (
        <p role="alert" data-testid="person-error">
          {error}
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 96, Component: () => <th>Transfer</th> }),
  PersonCells.fill({ order: 96, Component: TransferCell }),
];
