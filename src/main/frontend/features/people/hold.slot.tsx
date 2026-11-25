import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { peopleKey } from './usePeople';
import type { Person } from './usePeople';

/**
 * Whether a person is on hold, and the button that puts them on hold or takes them off it. While
 * held, their OPEN claims count in no live total; their SETTLED claims still do. A refused hold
 * shows the person's error until the next hold is pressed.
 */
function PersonHold({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const queryClient = useQueryClient();
  const [hold, submit] = useSubmitOnce({
    mutationFn: (body: { user: string }) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/hold`, body),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
  });

  return (
    <>
      <td data-testid="person-hold">{person.held ? 'yes' : 'no'}</td>
      <td>
        <button
          type="button"
          data-testid="person-hold-toggle"
          disabled={hold.isPending}
          onClick={() => submit({ user })}
        >
          {person.held ? 'Release' : 'Hold'}
        </button>
        {hold.isError && <span role="alert" data-testid="person-error"> The hold could not be changed.</span>}
      </td>
    </>
  );
}

export const contributions = [
  PersonColumns.fill({
    order: 40,
    Component: () => (
      <>
        <th>On hold</th>
        <th />
      </>
    ),
  }),
  PersonCells.fill({ order: 40, Component: PersonHold }),
];
