import { PersonRow } from '../../slots/defs/personRow';
import { useHoldPerson, usePeople } from './people';

/** A person's hold: whether they are held, and the button that holds or releases them. */
function PersonHold({ sheet, personId }: { sheet: string; personId: number }) {
  const people = usePeople(sheet);
  const hold = useHoldPerson(sheet, personId);
  const person = people.data?.find((p) => p.id === personId);
  return (
    <td>
      Held <span data-testid="person-hold">{person?.held ? 'yes' : 'no'}</span>{' '}
      <button
        type="button"
        data-testid="person-hold-toggle"
        disabled={hold.isPending || !person}
        onClick={() => {
          hold.reset();
          if (person) hold.mutate(!person.held);
        }}
      >
        {person?.held ? 'Release' : 'Hold'}
      </button>
      {hold.isError && <p data-testid="person-error">Could not change the hold.</p>}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 40, Component: PersonHold });
