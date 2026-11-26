import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { useColumnShown } from './columns';
import { usePersonRowAction } from './usePersonRowAction';
import { peopleKey, type PersonView } from './usePeople';

function AliasesHead() {
  return <th>Aliases</th>;
}

// The person's aliases (sorted as names are compared, ignoring case), an entry and a button that adds
// one. The quick-add bar and the paste box find the person by an alias as by the name. The server
// refuses a blank alias and one equal (ignoring case) to any name or alias on the sheet
// or on any other sheet of its tree.
function PersonAliases({ sheetId, user, person }: { sheetId: string; user: string; person: PersonView }) {
  const showColumn = useColumnShown(user, 'aliases');
  const [alias, setAlias] = useState('');
  const queryClient = useQueryClient();

  const add = useSingleFlightMutation({
    mutationFn: (value: string) =>
      value.trim() === ''
        ? Promise.reject(new Error('blank alias'))
        : postJson<PersonView>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/aliases`, {
            alias: value,
            user,
          }),
    onSuccess: async () => {
      setAlias('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });

  const announce = usePersonRowAction(person.id, add.reset);

  return (
    <td>
      {showColumn && <span data-testid="person-aliases">{(person.aliases ?? []).join(', ')}</span>}{' '}
      <input
        data-testid="person-alias-input"
        aria-label="Alias"
        placeholder="Alias"
        value={alias}
        onChange={(e) => {
          setAlias(e.target.value);
          add.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-alias-add"
        disabled={add.isPending}
        onClick={() => {
          announce();
          add.reset();
          add.mutate(alias);
        }}
      >
        Add alias
      </button>
      {add.isError && (
        <p role="alert" data-testid="person-error">
          The alias could not be added.
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 52, Component: AliasesHead }),
  PersonCells.fill({ order: 52, Component: PersonAliases }),
];
