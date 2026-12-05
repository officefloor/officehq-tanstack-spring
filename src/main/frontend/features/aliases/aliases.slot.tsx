import { Col } from '../columns/columns';
import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { addAlias, peopleKey } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { useRowError } from '../people/rowError';

// The "Aliases" column of the people table: the other names the person goes by, sorted as names
// are compared, and an entry with the button that adds one. An alias shares the names' uniqueness
// on the sheet; the quick-add bar and the paste box find a person by an alias as by the name.
function AliasCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [alias, setAlias] = useState('');
  const [error, setError] = useRowError(person.id);

  const add = useSingleMutation({
    mutationFn: (a: string) => addAlias(sheetId, person.id, a, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      setAlias('');
    },
    onError: () => setError('The alias could not be added.'),
  });

  return (
    <td>
      <Col id="aliases"><span data-testid="person-aliases">{(person.aliases ?? []).join(', ')}</span>{' '}</Col>
      <input
        data-testid="person-alias-input"
        aria-label="Alias"
        placeholder="alias"
        value={alias}
        onChange={(e) => {
          setAlias(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-alias-add"
        disabled={add.isPending}
        onClick={() => {
          setError('');
          if (alias.trim() === '') {
            setError('An alias cannot be blank.');
            return;
          }
          add.mutate(alias);
        }}
      >
        Add alias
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
  PersonColumnHeads.fill({ order: 5, Component: () => <th>Aliases</th> }),
  PersonColumnCells.fill({ order: 5, Component: AliasCell }),
];
