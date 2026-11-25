import { useState } from 'react';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { PersonForm } from './PersonForm';
import { QuickAdd } from './QuickAdd';
import { usePeople } from './usePeople';

/** The people on the sheet, in the order they were added, with the form that adds or edits them. */
function People({ sheetId, user }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  // Which person's editor is open lives in the URL (`editPerson`).
  const [editId, setEditId] = useSearchParam('editPerson', asString);
  const editing = people.data?.find((p) => String(p.id) === editId);
  // Each press of Edit opens the editor afresh, with the person as last read from the store.
  const [opened, setOpened] = useState(0);

  return (
    <section data-testid="people">
      <h2>People</h2>
      <PersonForm
        key={editing ? `edit-${editing.id}-${opened}` : 'add'}
        sheetId={sheetId}
        user={user}
        editing={editing}
        onDone={() => setEditId(undefined)}
      />
      <QuickAdd sheetId={sheetId} user={user} />
      {people.isError && <p role="alert" data-testid="people-error">The people could not be read.</p>}
      <table data-testid="people-list">
        <thead>
          <tr>
            <th>Name</th>
            <th>Grade</th>
            <th />
            <PersonColumns.Slot sheetId={sheetId} />
          </tr>
        </thead>
        <tbody>
          {(people.data ?? []).map((p) => (
            <tr key={p.id} data-testid={`person-row-${p.id}`}>
              <td data-testid="person-name">{p.name}</td>
              <td data-testid="person-grade">{p.grade}</td>
              <td>
                <button type="button" data-testid={`person-edit-${p.id}`} onClick={() => {
                    setOpened((n) => n + 1);
                    setEditId(String(p.id));
                  }}>
                  Edit
                </button>
              </td>
              <PersonCells.Slot sheetId={sheetId} user={user} person={p} />
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 10, Component: People });
