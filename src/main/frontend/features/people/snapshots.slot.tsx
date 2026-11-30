import { PersonRow } from '../../slots/defs/personRow';
import { usePeople } from './people';

/** A person's snapshot lines, oldest first: the day being left at each change of the sheet's today, and
 *  their due-total on it. */
function PersonSnapshots({ sheet, personId }: { sheet: string; personId: number }) {
  const people = usePeople(sheet);
  const person = people.data?.find((p) => p.id === personId);
  return (
    <td>
      {(person?.snapshots ?? []).map((line, i) => (
        <div key={i} data-testid="person-snapshot-line">
          {line}
        </div>
      ))}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 31, Component: PersonSnapshots });
