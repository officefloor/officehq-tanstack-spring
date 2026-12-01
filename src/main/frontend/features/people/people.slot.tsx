import { useState, type FormEvent } from 'react';
import { HttpError } from '../../api/http';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { SheetView } from '../../slots/defs/sheetView';
import { GRADES, usePeople, useSavePerson, type Grade, type Person } from './usePeople';

/** The people on the sheet: a form to add one or edit one, and the list in the order added. */
function People({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId);
  const save = useSavePerson(sheetId);
  const [editId, setEditId] = useState<number | null>(null);
  const [name, setName] = useState('');
  const [grade, setGrade] = useState<Grade>('A');

  const resetForm = () => {
    setEditId(null);
    setName('');
    setGrade('A');
  };

  const openEditor = (p: Person) => {
    save.reset();
    setEditId(p.id);
    setName(p.name);
    setGrade(p.grade);
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    save.reset();
    // an empty name (400) or a name already on the sheet (409) is refused by the server: the form
    // keeps its values and shows its error
    save.mutate({ id: editId, input: { name, grade } }, { onSuccess: resetForm });
  };

  return (
    <section data-testid="people">
      <h2>People</h2>
      <form data-testid="person-form" onSubmit={submit}>
        <label>
          Name{' '}
          <input
            data-testid="person-form-name"
            value={name}
            onChange={(e) => {
              setName(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <label>
          Grade{' '}
          <select
            data-testid="person-form-grade"
            value={grade}
            onChange={(e) => {
              setGrade(e.target.value as Grade);
              save.reset();
            }}
          >
            {GRADES.map((g) => (
              <option key={g} value={g}>
                {g}
              </option>
            ))}
          </select>
        </label>{' '}
        <button type="submit" data-testid="person-form-submit" disabled={save.isPending}>
          {editId === null ? 'Add' : 'Save'}
        </button>
        {editId !== null && (
          <>
            {' '}
            <button
              type="button"
              data-testid="person-form-cancel"
              onClick={() => {
                save.reset();
                resetForm();
              }}
            >
              Cancel
            </button>
          </>
        )}
        {save.isError && (
          <p role="alert" data-testid="person-form-error">
            {save.error instanceof HttpError && save.error.status === 409
              ? 'That name is already in use on this sheet.'
              : 'Enter a name and a grade (A, B or C).'}
          </p>
        )}
      </form>
      <table data-testid="people-list">
        <thead>
          <tr>
            <th>Name</th>
            <th>Grade</th>
            <th />
            <PersonHead.Slot sheetId={sheetId} />
          </tr>
        </thead>
        <tbody>
          {(people.data ?? []).map((p) => (
            <tr key={p.id} data-testid={`person-row-${p.id}`}>
              <td data-testid="person-name" style={{ whiteSpace: 'pre' }}>{p.name}</td>
              <td data-testid="person-grade">{p.grade}</td>
              <td>
                <button type="button" data-testid={`person-edit-${p.id}`} onClick={() => openEditor(p)}>
                  Edit
                </button>
              </td>
              <PersonRow.Slot sheetId={sheetId} personId={p.id} />
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetView.fill({ order: 10, Component: People });
