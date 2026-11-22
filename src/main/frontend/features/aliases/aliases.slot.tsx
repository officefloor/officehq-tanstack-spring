import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { peopleKey, peoplePath } from '../people/people';
import type { Person } from '../people/people';
import { usePersonError } from '../people/personError';
import { useColumnShown } from '../columns/columns';

/** A name as compared for uniqueness on the sheet: trimmed, ignoring case. */
const keyOf = (name: string) => name.trim().toLowerCase();

/**
 * A person's aliases (sorted as names are compared, comma and space separated), and the control
 * that adds one more. An alias shares the uniqueness of the sheet's names.
 */
function AliasCell({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const queryClient = useQueryClient();
  const showaliases = useColumnShown(user, sheet, 'aliases');
  const [alias, setAlias] = useState('');
  const [error, setError] = usePersonError(sheet, person.id);
  const once = useSubmitOnce();

  const shown = [...(person.aliases ?? [])].sort((a, b) => {
    const x = keyOf(a);
    const y = keyOf(b);
    return x < y ? -1 : x > y ? 1 : 0;
  });

  const add = useMutation({
    onSettled: once.release,
    mutationFn: (value: string) => postJson<Person>(`${peoplePath(sheet)}/${person.id}/aliases`, { user, alias: value }),
    onSuccess: async () => {
      setAlias('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 409
          ? 'That alias is already a name or alias on this sheet or its tree.'
          : 'This alias could not be added.',
      ),
  });

  const press = () => {
    setError('');
    if (alias.trim() === '') {
      setError('Type an alias to add.');
      return;
    }
    if (!once.take()) return;
    add.mutate(alias);
  };

  return (
    <td>
      {showaliases && <span data-testid="person-aliases">{shown.join(', ')}</span>}{' '}
      <input
        data-testid="person-alias-input"
        placeholder="Alias"
        value={alias}
        onChange={(e) => {
          setAlias(e.target.value);
          setError('');
        }}
      />{' '}
      <button type="button" data-testid="person-alias-add" disabled={add.isPending} onClick={press}>
        Add alias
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
  PersonColumns.fill({ order: 5, Component: () => <th>Aliases</th> }),
  PersonCells.fill({ order: 5, Component: AliasCell }),
];
