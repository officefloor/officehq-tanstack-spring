import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { peopleKey, usePeople, type Person } from './people';

function HoldHead() {
  return <th>Hold</th>;
}

// Whether the person is on hold, and the button that puts them on hold or takes them off it. While held, their OPEN
// claims count in no live total (their own, the sheet's, a period's); their SETTLED claims still do.
function PersonHold({ sheet, personId }: { sheet: string; personId: number }) {
  const qc = useQueryClient();
  const people = usePeople(sheet);
  const person = people.data?.find((p) => p.id === personId);
  const once = useSubmitOnce();
  const hold = useMutation({
    mutationFn: () => postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${personId}/hold`, {}),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
  });
  const held = person?.held ?? false;

  return (
    <td>
      <span data-testid="person-hold">{held ? 'yes' : 'no'}</span>{' '}
      <button
        type="button"
        data-testid="person-hold-toggle"
        disabled={hold.isPending}
        onClick={() =>
          once(() => {
            hold.reset();
            return hold.mutateAsync();
          })
        }
      >
        {held ? 'Release' : 'Hold'}
      </button>
      {hold.isError && (
        <span data-testid="person-error" role="alert">
          {' '}This person could not be put on or taken off hold.
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 35, Component: HoldHead }),
  PersonCells.fill({ order: 35, Component: PersonHold }),
];
