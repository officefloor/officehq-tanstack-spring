import { useState } from 'react';
import { useColumnShown } from '../columns/useColumns';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { peopleKey } from './usePeople';
import { useRowAction } from './useRowAction';
import type { Person } from './usePeople';

/**
 * A person's aliases (sorted as names are compared, comma and space separated), and the entry and
 * button that add one. An alias shares the names' uniqueness on the sheet; a blank or taken one is
 * refused with the person's error, which goes as soon as the entry is changed or the next action on
 * the row is taken.
 */
function PersonAliases({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const shown = useColumnShown(sheetId, user);
  const [alias, setAlias] = useState('');
  const queryClient = useQueryClient();
  const [add, submit] = useSubmitOnce({
    mutationFn: (body: { alias: string; user: string }) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/aliases`, body),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      setAlias('');
    },
  });
  const taken = useRowAction(person.id, add.reset);

  return (
    <>
    {shown('aliases') && <td data-testid="person-aliases">{(person.aliases ?? []).join(', ')}</td>}
    <td>
      <input
        data-testid="person-alias-input"
        aria-label="Alias"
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
          taken();
          submit({ alias, user });
        }}
      >
        Add alias
      </button>
      {add.isError && <span role="alert" data-testid="person-error"> The alias could not be added.</span>}
    </td>
    </>
  );
}

export const contributions = [
  PersonColumns.fill({
    order: 5,
    Component: ({ sheetId, user }: { sheetId: string; user: string }) => {
      const shown = useColumnShown(sheetId, user);
      return (
      <>
        {shown('aliases') && <th>Aliases</th>}
        <th />
      </>
      );
    },
  }),
  PersonCells.fill({ order: 5, Component: PersonAliases }),
];
