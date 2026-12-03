import { useState } from 'react';
import { HttpError } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { usePeople } from '../people/usePeople';
import { usePersonRowAction } from '../people/usePersonRowAction';
import { useMergePerson } from './useMergePerson';

function MergeHead() {
  return <th>Merge</th>;
}

/**
 * The control that merges the person into another chosen by name: once merged they leave the
 * list. A refused merge (not a steward, the same person, either retired) shows the person's error,
 * which the next choice or press clears.
 */
function PersonMerge({ sheetId, personId }: { sheetId: string; personId: number }) {
  const people = usePeople(sheetId).data ?? [];
  const merge = useMergePerson(sheetId, personId);
  const mergeOnce = useSubmitOnce(merge);
  const touchRow = usePersonRowAction(sheetId, personId, merge.reset);
  const [chosen, setChosen] = useState('');
  return (
    <td data-testid="person-merging">
      <select
        data-testid="person-merge-into"
        value={chosen}
        onChange={(e) => {
          setChosen(e.target.value);
          merge.reset();
        }}
      >
        <option value="">Merge into…</option>
        {people.map((p) => (
          <option key={p.id} value={String(p.id)}>
            {p.name}
          </option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="person-merge"
        disabled={merge.isPending || chosen === ''}
        onClick={() => {
          touchRow();
          mergeOnce(Number(chosen));
        }}
      >
        Merge
      </button>
      {merge.isError && (
        <p role="alert" data-testid="person-error">
          {merge.error instanceof HttpError && merge.error.status === 403
            ? 'Only a steward may merge people.'
            : 'The person could not be merged into that person.'}
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 95, Component: MergeHead }),
  PersonRow.fill({ order: 95, Component: PersonMerge }),
];
