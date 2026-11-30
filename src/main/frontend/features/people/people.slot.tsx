import { useState } from 'react';
import { PersonRow } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useEditingPerson, usePeople, useShowRetired } from './people';
import { PersonForm } from './PersonForm';
import { QuickAdd } from './QuickAdd';

/** The sheet's people, in the order they were added, with the form to add or edit one. */
function People({ sheet }: { sheet: string }) {
  const people = usePeople(sheet);
  const [editingId, setEditing] = useEditingPerson();
  const editing = people.data?.find((p) => String(p.id) === editingId);
  // Counts each press of an edit button, so opening the editor again re-loads the person even
  // when the same person's editor is already open.
  const [opened, setOpened] = useState(0);
  const [showRetired, setShowRetired] = useShowRetired();
  // a retired person has no row at all unless "show retired" is on
  const listed = people.data?.filter((p) => showRetired || !p.retired);
  return (
    <section data-testid="people">
      <h2>People</h2>
      {/* keyed so opening an editor (or closing it) re-fills the form from that person */}
      <PersonForm key={editing ? `edit-${editing.id}-${opened}` : 'add'} sheet={sheet} editing={editing} />
      <QuickAdd sheet={sheet} />
      <label>
        <input
          type="checkbox"
          data-testid="show-retired"
          checked={showRetired}
          onChange={(e) => setShowRetired(e.target.checked ? true : undefined)}
        />{' '}
        Show retired
      </label>
      {people.isError && <p data-testid="people-error">Could not load the people.</p>}
      <table data-testid="people-list">
        <tbody>
          {listed?.map((p) => (
            <tr key={p.id} data-testid={`person-row-${p.id}`}>
              <td data-testid="person-name" style={{ whiteSpace: 'pre' }}>{p.name}</td>
              <td data-testid="person-grade">{p.grade}</td>
              <PersonRow.Slot sheet={sheet} personId={p.id} />
              <td>
                <button type="button" data-testid={`person-edit-${p.id}`} onClick={() => {
                    setOpened((n) => n + 1);
                    setEditing(String(p.id));
                  }}>
                  Edit
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 10, Component: People });
