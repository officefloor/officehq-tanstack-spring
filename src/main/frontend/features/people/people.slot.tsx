import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson, putJson } from '../../api/http';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { SheetMain } from '../../slots/defs/sheetMain';
import { asNumber, useSearchParam } from '../../url/useSearchParam';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { GRADES, peopleKey, usePeople } from './people';
import type { Person } from './people';

type Fields = { name: string; grade: string };
const EMPTY: Fields = { name: '', grade: 'A' };

/** The sheet's people: a form that adds a person (or edits the one opened), and the list. */
function People({ sheetId, user }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  // Which person's editor is open lives in the URL.
  const [editingId, setEditingId] = useSearchParam('editPerson', asNumber);
  const [fields, setFields] = useState<Fields>(EMPTY);
  // The version of the person the editor loaded; a save is refused if someone saved since.
  const [version, setVersion] = useState<number | undefined>(undefined);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();

  const base = `/api/sheets/${encodeURIComponent(sheetId)}/people`;
  const save = useMutation({
    mutationFn: (f: Fields) =>
      editingId === undefined
        ? postJson<Person>(base, { user, ...f })
        : putJson<Person>(`${base}/${editingId}`, { user, ...f, version }),
    onSuccess: async () => {
      setFields(EMPTY);
      setVersion(undefined);
      setEditingId(undefined);
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
    onError: async (e) => {
      if (e instanceof HttpError && e.status === 412) {
        // Someone else saved this person since the editor loaded it: show what is stored now.
        await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
        const current = queryClient.getQueryData<Person[]>(peopleKey(sheetId))?.find((p) => p.id === editingId);
        if (current) {
          setFields({ name: current.name, grade: current.grade });
          setVersion(current.version);
        }
        setError('Someone else saved this person since you opened it. The form now shows their changes.');
        return;
      }
      setError(
        e instanceof HttpError && e.status === 409
          ? 'That name is already in use on this sheet.'
          : 'That person could not be saved.',
      );
    },
  });
  const once = useSubmitOnce();

  const change = (f: Partial<Fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    setError('');
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    if (fields.name.trim() === '') {
      setError('Enter a name.');
      return;
    }
    once(() => save.mutateAsync(fields));
  };

  const openEditor = (p: Person) => {
    setError('');
    setFields({ name: p.name, grade: p.grade });
    setVersion(p.version);
    setEditingId(p.id);
  };

  const cancel = () => {
    setError('');
    setFields(EMPTY);
    setVersion(undefined);
    setEditingId(undefined);
  };

  return (
    <section data-testid="people-panel">
      <h2>People</h2>
      <form data-testid="person-form" onSubmit={submit}>
        <label>
          Name{' '}
          <input
            data-testid="person-form-name"
            value={fields.name}
            onChange={(e) => change({ name: e.target.value })}
          />
        </label>{' '}
        <label>
          Grade{' '}
          <select
            data-testid="person-form-grade"
            value={fields.grade}
            onChange={(e) => change({ grade: e.target.value })}
          >
            {GRADES.map((g) => (
              <option key={g} value={g}>
                {g}
              </option>
            ))}
          </select>
        </label>{' '}
        <button type="submit" data-testid="person-form-submit" disabled={save.isPending}>
          {editingId === undefined ? 'Add' : 'Save'}
        </button>
        {editingId !== undefined && (
          <button type="button" data-testid="person-form-cancel" onClick={cancel}>
            Cancel
          </button>
        )}
        {error && (
          <p role="alert" data-testid="person-form-error">
            {error}
          </p>
        )}
      </form>
      <table data-testid="people-list">
        <thead>
          <tr>
            <th>Name</th>
            <th>Grade</th>
            <th />
            <PeopleHead.Slot sheetId={sheetId} user={user} />
          </tr>
        </thead>
        <tbody>
          {(people.data ?? []).map((p) => (
            <tr key={p.id} data-testid={`person-row-${p.id}`}>
              <td data-testid="person-name">{p.name}</td>
              <td data-testid="person-grade">{p.grade}</td>
              <td>
                <button type="button" data-testid={`person-edit-${p.id}`} onClick={() => openEditor(p)}>
                  Edit
                </button>
              </td>
              <PersonRow.Slot sheetId={sheetId} user={user} person={p} />
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 10, Component: People });
