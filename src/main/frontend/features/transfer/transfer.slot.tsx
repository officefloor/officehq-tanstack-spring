import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError } from '../../api/http';
import { useSingleMutation } from '../../query/useSingleMutation';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { sheetKey } from '../sheet/sheetQuery';
import { transferPerson, undoTransfer } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { useRowError } from '../people/rowError';

// The "Transfer" column of the people table: the id of another sheet and the button that moves the
// person there (a steward only), with their grades, terms, contact, aliases and claims. The person
// leaves this sheet, so every figure on it is read again.
function TransferCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [to, setTo] = useState('');
  const [error, setError] = useRowError(person.id);

  const transfer = useSingleMutation({
    mutationFn: (toSheet: string) => transferPerson(sheetId, person.id, toSheet, user),
    onSuccess: async () => {
      setTo('');
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Only a steward can transfer a person.'
          : e instanceof HttpError && e.status === 409
            ? 'The person cannot be transferred there (this sheet, a retired person, or a name, alias or contact already on that sheet).'
            : e instanceof HttpError && e.status === 422
              ? 'Give the id of the sheet to transfer to.'
              : 'The person could not be transferred.',
      ),
  });

  const undo = useSingleMutation({
    mutationFn: () => undoTransfer(sheetId, person.id, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Only a steward can undo a transfer.'
          : e instanceof HttpError && e.status === 409
            ? 'The transfer cannot be undone (the person did not arrive by transfer, or not on this day).'
            : 'The transfer could not be undone.',
      ),
  });

  return (
    <td>
      <input
        data-testid="person-transfer-to"
        aria-label="Transfer to sheet"
        placeholder="Sheet id"
        value={to}
        onChange={(e) => {
          setTo(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-transfer"
        disabled={transfer.isPending}
        onClick={() => {
          setError('');
          if (to.trim() === '') {
            setError('Give the id of the sheet to transfer to.');
            return;
          }
          transfer.mutate(to.trim());
        }}
      >
        Transfer
      </button>{' '}
      <button
        type="button"
        data-testid="person-transfer-undo"
        disabled={undo.isPending}
        onClick={() => {
          setError('');
          undo.mutate();
        }}
      >
        Undo transfer
      </button>
      {error && (
        <span data-testid="person-error" role="alert">
          {error}
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 62, Component: () => <th>Transfer</th> }),
  PersonColumnCells.fill({ order: 62, Component: TransferCell }),
];
