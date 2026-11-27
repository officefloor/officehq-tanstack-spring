import { useMutation, useQueryClient } from '@tanstack/react-query';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/submitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { peopleKey } from './people';
import type { Person } from './people';

// Hold: on a person's row whether they are on hold, and a button that puts them on hold or takes
// them off it. While held, their OPEN (and PENDING) claims count in no live total (their settled ones still do).

function HoldHead() {
  return (
    <>
      <th>Hold</th>
      <th />
    </>
  );
}

function PersonHold({ person }: { person: Person }) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const toggle = useMutation({
    mutationFn: (hold: boolean) =>
      postJson<Person>(
        `/api/sheets/${encodeURIComponent(sheet)}/people/${person.id}/${hold ? 'hold' : 'release'}`,
        { by: user },
      ),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
  });
  const run = useSubmitOnce(toggle);

  return (
    <>
      <td data-testid="person-hold">{person.held ? 'yes' : 'no'}</td>
      <td>
        <button
          type="button"
          data-testid="person-hold-toggle"
          disabled={toggle.isPending}
          onClick={() => run(!person.held)}
        >
          {person.held ? 'Release' : 'Hold'}
        </button>
        {toggle.isError && (
          <span data-testid="person-error">
            The hold could not be changed (someone else may have changed it; re-load the sheet).
          </span>
        )}
      </td>
    </>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 35, Component: HoldHead }),
  PersonColumns.fill({ order: 35, Component: PersonHold }),
];
