import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson, putJson } from '../../api/http';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { GRADES, peopleKey, peoplePath, useEditingPerson, usePeople } from './people';
import type { Grade, Person } from './people';
import { dueKey } from '../due/due';

/** The sheet's people: a form to add (or edit) a person, and the list in the order added. */
function People({ user, sheet }: { user: string; sheet: string }) {
  const people = usePeople(sheet);
  const [editing, setEditing] = useEditingPerson();
  const [name, setName] = useState('');
  const [grade, setGrade] = useState<Grade>('A');
  const [error, setError] = useState('');
  const queryClient = useQueryClient();

  const list = people.data ?? [];
  const editingPerson = list.find((p) => String(p.id) === editing);

  // The editor named in the URL (e.g. after a browser refresh) fills the form once it is known.
  const [filledFor, setFilledFor] = useState('');
  useEffect(() => {
    if (editingPerson && filledFor !== editing) {
      setName(editingPerson.name);
      setGrade(editingPerson.grade);
      setFilledFor(editing);
    }
  }, [editingPerson, editing, filledFor]);

  const reset = () => {
    setEditing(undefined);
    setFilledFor('');
    setName('');
    setGrade('A');
    setError('');
  };

  const save = useMutation({
    mutationFn: (body: { name: string; grade: Grade; id?: number }) =>
      body.id === undefined
        ? postJson<Person>(peoplePath(sheet), { user, name: body.name, grade: body.grade })
        : putJson<Person>(`${peoplePath(sheet)}/${body.id}`, { user, name: body.name, grade: body.grade }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
      reset();
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 409
          ? 'That name is already in use on this sheet.'
          : 'That person could not be saved.',
      ),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    if (!name.trim()) {
      setError('A name is required.');
      return;
    }
    save.mutate({ name: name.trim(), grade, id: editingPerson?.id });
  };

  const openEditor = (p: Person) => {
    setError('');
    setName(p.name);
    setGrade(p.grade);
    setFilledFor(String(p.id));
    setEditing(String(p.id));
  };

  return (
    <section data-testid="people-panel">
      <h2>People</h2>
      <form onSubmit={submit} data-testid="person-form">
        <label>
          Name{' '}
          <input
            data-testid="person-form-name"
            value={name}
            onChange={(e) => {
              setName(e.target.value);
              setError('');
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
              setError('');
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
          {editingPerson ? 'Save' : 'Add'}
        </button>
        {editingPerson && (
          <>
            {' '}
            <button type="button" data-testid="person-form-cancel" onClick={reset}>
              Cancel
            </button>
          </>
        )}
        {error && (
          <p role="alert" data-testid="person-form-error">
            {error}
          </p>
        )}
      </form>
      {people.isError && <p role="alert" data-testid="people-error">The people could not be loaded.</p>}
      <table data-testid="people-list">
        <thead>
          <tr>
            <th>Name</th>
            <th>Grade</th>
            <th />
            <PersonColumns.Slot user={user} sheet={sheet} />
          </tr>
        </thead>
        <tbody>
          {list.map((p) => (
            <tr key={p.id} data-testid={`person-row-${p.id}`}>
              <td data-testid="person-name" style={{ whiteSpace: 'pre' }}>
                {p.name}
              </td>
              <td data-testid="person-grade">{p.grade}</td>
              <td>
                <button type="button" data-testid={`person-edit-${p.id}`} onClick={() => openEditor(p)}>
                  Edit
                </button>
              </td>
              <PersonCells.Slot user={user} sheet={sheet} person={p} />
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 10, Component: People });
