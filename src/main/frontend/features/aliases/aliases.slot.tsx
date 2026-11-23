import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { peopleKey } from '../people/people';
import type { Person } from '../people/people';
import { useRowError } from '../people/rowError';
import { useShowsColumn } from '../columns/columns';

function AliasesHead() {
  return <th>Aliases</th>;
}

/** The person's aliases (sorted as names are compared, ignoring case) and the control that adds
 *  one. An alias shares the names' uniqueness on the sheet; the quick-add bar and the paste box
 *  find a person by an alias as well as by the name. */
function PersonAliases({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const shows = useShowsColumn(sheetId, user);
  const [alias, setAlias] = useState('');
  const { error, setError, act } = useRowError(person.id);
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const add = useMutation({
    mutationFn: (a: string) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/aliases`, {
        user,
        alias: a,
      }),
    onSuccess: async () => {
      setAlias('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
    onError: () => setError('That alias is already a name or alias on this sheet.'),
  });
  return (
    <td>
      {shows('aliases') && (
        <>
        <span data-testid="person-aliases">{(person.aliases ?? []).join(', ')}</span>{' '}
        </>
      )}
      <input
        data-testid="person-alias-input"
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
          act();
          const a = alias.trim();
          if (a === '') {
            setError('Enter an alias.');
            return;
          }
          once(() => add.mutateAsync(a));
        }}
      >
        Add alias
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
  PeopleHead.fill({ order: 5, Component: AliasesHead }),
  PersonRow.fill({ order: 5, Component: PersonAliases }),
];
