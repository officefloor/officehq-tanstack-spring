import { useState } from 'react';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { asFlag, asString, useSearchParam } from '../../url/useSearchParam';
import { PersonForm } from './PersonForm';
import { QuickAdd } from './QuickAdd';
import { ExportPeople } from './ExportPeople';
import { useSheetToday } from '../sheet/useSheet';
import { gradeOn, usePeople } from './usePeople';

/** The people on the sheet, in list order, with the form that adds or edits them. */
function People({ sheetId, user }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  // The grade shown is the one in force on the sheet's today.
  const today = useSheetToday(sheetId);
  // Which person's editor is open lives in the URL (`editPerson`).
  const [editId, setEditId] = useSearchParam('editPerson', asString);
  const editing = people.data?.find((p) => String(p.id) === editId);
  // Each press of Edit opens the editor afresh, with the person as last read from the store.
  const [opened, setOpened] = useState(0);
  // Why the last edit was refused: its editor closes and the add form shows the message.
  const [refusal, setRefusal] = useState<string | null>(null);
  // Retired people are left out of the list unless "show retired" is on. It lives in the URL
  // (`showRetired`), so loading a sheet leaves it as it is; it is off when the screen opens.
  const [showRetired, setShowRetired] = useSearchParam('showRetired', asFlag);
  const shownPeople = (people.data ?? []).filter((p) => showRetired || !p.retired);

  return (
    <section data-testid="people">
      <h2>People</h2>
      <PersonForm
        key={editing ? `edit-${editing.id}-${opened}` : 'add'}
        sheetId={sheetId}
        user={user}
        editing={editing}
        onDone={() => setEditId(undefined)}
        onRefused={(message) => {
          setEditId(undefined);
          setRefusal(message);
        }}
        refusal={editing ? null : refusal}
        onClearRefusal={() => setRefusal(null)}
      />
      <QuickAdd sheetId={sheetId} user={user} />
      <label>
        <input
          type="checkbox"
          data-testid="show-retired"
          checked={showRetired}
          onChange={(e) => setShowRetired(e.target.checked ? true : undefined)}
        />{' '}
        Show retired
      </label>{' '}
      <ExportPeople sheetId={sheetId} />
      {people.isError && <p role="alert" data-testid="people-error">The people could not be read.</p>}
      <table data-testid="people-list">
        <thead>
          <tr>
            <th>Name</th>
            <th>Grade</th>
            <th>Terms</th>
            <th>Contact</th>
            <th>Tags</th>
            <th>From sheet</th>
            <th />
            <PersonColumns.Slot sheetId={sheetId} />
          </tr>
        </thead>
        <tbody>
          {shownPeople.map((p) => (
            <tr key={p.id} data-testid={`person-row-${p.id}`}>
              <td data-testid="person-name">{p.name}</td>
              <td data-testid="person-grade">{gradeOn(p, today)}</td>
              <td data-testid="person-terms">{p.terms ?? ''}</td>
              <td data-testid="person-contact">{p.contact ?? ''}</td>
              <td data-testid="person-tags">{(p.tags ?? []).join(', ')}</td>
              <td data-testid="person-origin">{p.originSheetId ?? ''}</td>
              <td>
                <button type="button" data-testid={`person-edit-${p.id}`} onClick={() => {
                    setOpened((n) => n + 1);
                    setRefusal(null);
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
