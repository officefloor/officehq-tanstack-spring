import { useState } from 'react';
import { useColumnShown } from './columns';
import { PersonRow } from '../../slots/defs/personRow';
import { useRowAction } from './rowAction';
import { useAddAlias, usePeople } from './people';

/** A person's aliases (sorted as names are compared, comma and space separated), and the entry and
 *  button that add one. */
function PersonAliases({ sheet, personId }: { sheet: string; personId: number }) {
  const people = usePeople(sheet);
  const add = useAddAlias(sheet, personId);
  const person = people.data?.find((p) => p.id === personId);
  const [alias, setAlias] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    add.reset();
  };
  const acted = useRowAction(personId, changed);
  const shown = useColumnShown();
  return (
    <td>
      {shown('aliases') && <>Aliases <span data-testid="person-aliases">{(person?.aliases ?? []).join(', ')}</span>{' '}</>}
      <input
        data-testid="person-alias-input"
        placeholder="Alias"
        size={10}
        value={alias}
        onChange={(e) => {
          setAlias(e.target.value);
          changed();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-alias-add"
        disabled={add.isPending || !person}
        onClick={() => {
          acted();
          if (alias.trim() === '') {
            setInvalid(true);
            return;
          }
          add.mutate(alias, { onSuccess: () => setAlias('') });
        }}
      >
        Add alias
      </button>
      {(invalid || add.isError) && (
        <p data-testid="person-error">
          {invalid ? 'An alias may not be blank.' : 'That alias is already a name or alias on the sheet or its tree.'}
        </p>
      )}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 44, Component: PersonAliases });
