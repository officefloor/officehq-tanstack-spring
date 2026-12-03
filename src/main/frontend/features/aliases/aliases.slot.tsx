import { useState } from 'react';
import { HttpError } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { useColumnShown } from '../columns/useColumns';
import { usePersonRowAction } from '../people/usePersonRowAction';
import { useAddAlias, usePeople } from '../people/usePeople';

function AliasesHead() {
  return <th>Aliases</th>;
}

/**
 * The person's aliases (sorted as names are compared, comma and space separated) and the control
 * that adds one. A refused alias shows the person's error, which the next press or a change of the
 * entry clears.
 */
function PersonAliases({ sheetId, personId }: { sheetId: string; personId: number }) {
  const person = (usePeople(sheetId).data ?? []).find((p) => p.id === personId);
  const add = useAddAlias(sheetId, personId);
  const addOnce = useSubmitOnce(add);
  const touchRow = usePersonRowAction(sheetId, personId, add.reset);
  const [alias, setAlias] = useState('');
  const showAliases = useColumnShown(sheetId, 'aliases');
  return (
    <td data-testid="person-alias-cell">
      {showAliases && <><span data-testid="person-aliases">{(person?.aliases ?? []).join(', ')}</span>{' '}</>}
      <input
        data-testid="person-alias-input"
        placeholder="alias"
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
          touchRow();
          addOnce(alias, { onSuccess: () => setAlias('') });
        }}
      >
        Add alias
      </button>
      {add.isError && (
        <p role="alert" data-testid="person-error">
          {add.error instanceof HttpError && add.error.status === 400
            ? 'Enter an alias.'
            : add.error instanceof HttpError && add.error.status === 409
              ? 'That name or alias is already in use on this sheet or another sheet of its tree.'
              : 'The alias could not be added.'}
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 12, Component: AliasesHead }),
  PersonRow.fill({ order: 12, Component: PersonAliases }),
];
