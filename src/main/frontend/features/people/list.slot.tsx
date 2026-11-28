import { HomePage } from '../../slots/defs/homePage';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { EDITING_PARAM, usePeople } from './people';

// Every person on the sheet, in the order they were added, with their name and grade; other
// features add columns to it (slots/defs/personRow.ts).
function PeopleList({ sheet }: { sheet: string }) {
  const people = usePeople(sheet);
  const [, setEditing] = useSearchParam(EDITING_PARAM, asString);

  return (
    <table data-testid="people">
      <thead>
        <tr>
          <th>Name</th>
          <th>Grade</th>
          <PeopleHead.Slot />
          <th />
        </tr>
      </thead>
      <tbody>
        {(people.data ?? []).map((p) => (
          <tr key={p.id} data-testid={`person-row-${p.id}`}>
            <td data-testid="person-name">{p.name}</td>
            <td data-testid="person-grade">{p.grade}</td>
            <PersonCells.Slot sheet={sheet} personId={p.id} />
            <td>
              <button type="button" data-testid={`person-edit-${p.id}`} onClick={() => setEditing(String(p.id))}>
                Edit
              </button>
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

export const contribution = HomePage.fill({ order: 20, Component: PeopleList });
