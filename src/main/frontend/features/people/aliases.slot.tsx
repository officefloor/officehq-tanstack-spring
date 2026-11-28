import { Col } from './columns';
import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { postJson } from '../../api/http';
import { useRowAction } from '../../query/rowAction';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { peopleKey } from './people';
import type { Person } from './people';

// Aliases: on a person's row the other names they go by (sorted as names are compared, comma and
// space separated), and an entry that adds one. An alias shares the names' uniqueness on the sheet;
// the quick-add bar and the paste box find a person by an alias as well as by the name.

function AliasesHead() {
  return (
    <>
      <th>Aliases</th>
      <th />
    </>
  );
}

function PersonAliases({ person }: { person: Person }) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [alias, setAlias] = useState('');
  const add = useMutation({
    mutationFn: (a: string) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${person.id}/aliases`, {
        alias: a.trim(),
        by: user,
      }),
    onSuccess: async () => {
      setAlias('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
  });
  const run = useRowAction(`person-${person.id}`, add);

  return (
    <>
      <Col k="aliases"><td data-testid="person-aliases">{(person.aliases ?? []).join(', ')}</td></Col>
      <td>
        <input
          data-testid="person-alias-input"
          placeholder="Alias"
          value={alias}
          onChange={(e) => {
            setAlias(e.target.value);
            add.reset();
          }}
        />
        <button type="button" data-testid="person-alias-add" disabled={add.isPending} onClick={() => run(alias)}>
          Add alias
        </button>
        {add.isError && <span data-testid="person-error">The alias could not be added (blank, or already a name or alias on this sheet).</span>}
      </td>
    </>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 5, Component: AliasesHead }),
  PersonColumns.fill({ order: 5, Component: PersonAliases }),
];
