import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { peopleKey, type PersonView } from './usePeople';

function HoldHead() {
  return <th>Hold</th>;
}

// Whether the person is on hold, and the button that holds or releases them. While held, their open (OPEN/PENDING)
// claims count in no live total (their own, the sheet's, a period's); their SETTLED ones still do.
function PersonHold({ sheetId, user, person }: { sheetId: string; user: string; person: PersonView }) {
  const queryClient = useQueryClient();

  const hold = useSingleFlightMutation({
    mutationFn: (held: boolean) =>
      postJson<PersonView>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/hold`, { held, user }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });

  return (
    <td>
      <span data-testid="person-hold">{person.held ? 'yes' : 'no'}</span>{' '}
      <button
        type="button"
        data-testid="person-hold-toggle"
        disabled={hold.isPending}
        onClick={() => {
          hold.reset();
          hold.mutate(!person.held);
        }}
      >
        {person.held ? 'Release' : 'Hold'}
      </button>
      {hold.isError && (
        <p role="alert" data-testid="person-error">
          {person.held ? 'The person could not be released.' : 'The person could not be put on hold.'}
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 45, Component: HoldHead }),
  PersonCells.fill({ order: 45, Component: PersonHold }),
];
