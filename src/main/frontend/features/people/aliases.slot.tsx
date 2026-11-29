import { useColumnShown } from '../columns/columns';
import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { usePersonRowAction } from './rowAction';
import { compareNames, peopleKey, usePeople, type Person } from './people';

function AliasesHead() {
  return <th>Aliases</th>;
}

// A person's aliases (sorted as names are compared, comma and space separated) and the action that adds one. An alias
// shares the names' uniqueness on the sheet: a blank one, or one equal (ignoring case) to any name or alias on the
// sheet, is refused with the row's error. The quick-add bar and the paste box find the person by an alias too.
function PersonAliases({ sheet, personId }: { sheet: string; personId: number }) {
  const showAliases = useColumnShown('aliases');
  const qc = useQueryClient();
  const people = usePeople(sheet);
  const person = people.data?.find((p) => p.id === personId);
  const [alias, setAlias] = useState('');
  const once = useSubmitOnce();
  const add = useMutation({
    mutationFn: (value: string) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${personId}/aliases`, { alias: value }),
    onSuccess: async () => {
      setAlias('');
      await qc.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
  });
  const rowActionTaken = usePersonRowAction(sheet, personId, add.reset);
  const shown = [...(person?.aliases ?? [])].sort(compareNames).join(', ');

  return (
    <td>
      {showAliases && <><span data-testid="person-aliases">{shown}</span>{' '}</>}
      <input
        data-testid="person-alias-input"
        placeholder="alias"
        value={alias}
        onChange={(e) => {
          setAlias(e.target.value);
          add.reset();
        }}
      />
      <button
        type="button"
        data-testid="person-alias-add"
        disabled={add.isPending}
        onClick={() =>
          once(() => {
            add.reset();
            rowActionTaken();
            return add.mutateAsync(alias);
          })
        }
      >
        Add alias
      </button>
      {add.isError && (
        <span data-testid="person-error" role="alert">
          {' '}Enter an alias that is not already a name or alias on the sheet or its tree.
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 38, Component: AliasesHead }),
  PersonCells.fill({ order: 38, Component: PersonAliases }),
];
