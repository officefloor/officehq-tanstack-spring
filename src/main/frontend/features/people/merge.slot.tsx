import { useState } from 'react';
import { PersonRow } from '../../slots/defs/personRow';
import { useRowAction } from './rowAction';
import { useMergePerson, usePeople } from './people';

/** The picker of another person and the button that merge this person into them (a steward's
 *  action). Every person is offered: a merge into oneself, or of or into a retired person, or by
 *  anyone but a steward, is refused with the row's error. */
function PersonMerge({ sheet, personId }: { sheet: string; personId: number }) {
  const people = usePeople(sheet);
  const merge = useMergePerson(sheet, personId);
  const [into, setInto] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    merge.reset();
  };
  const acted = useRowAction(personId, changed);
  return (
    <td>
      <select
        data-testid="person-merge-into"
        value={into}
        onChange={(e) => {
          setInto(e.target.value);
          changed();
        }}
      >
        <option value="">Merge into…</option>
        {(people.data ?? []).map((p) => (
          <option key={p.id} value={String(p.id)}>{p.name}</option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="person-merge"
        disabled={merge.isPending}
        onClick={() => {
          acted();
          if (into === '') {
            setInvalid(true);
            return;
          }
          merge.mutate(Number(into));
        }}
      >
        Merge
      </button>
      {(invalid || merge.isError) && (
        <p data-testid="person-error">
          {invalid ? 'Choose the person to merge into.' : 'Could not merge the person.'}
        </p>
      )}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 46, Component: PersonMerge });
