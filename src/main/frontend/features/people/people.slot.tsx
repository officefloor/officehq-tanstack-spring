import { useEffect, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson, putJson } from '../../api/http';
import { SheetBody } from '../../slots/defs/sheetBody';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { asNumber, useSearchParam } from '../../url/useSearchParam';
import { GRADES, peopleKey, usePeople, type Grade, type PersonView } from './usePeople';

type Fields = { name: string; grade: Grade };
const EMPTY: Fields = { name: '', grade: 'A' };

// The people on the sheet: a form that adds a person, or edits one whose editor is open (the
// `editPerson` search param), and the list of everyone in the order they were added.
function People({ sheetId, user }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  const [editing, setEditing] = useSearchParam('editPerson', asNumber);
  const [fields, setFields] = useState<Fields>(EMPTY);
  const queryClient = useQueryClient();
  const base = `/api/sheets/${encodeURIComponent(sheetId)}/people`;

  const save = useMutation({
    mutationFn: ({ id, f }: { id: number | undefined; f: Fields }) =>
      id === undefined
        ? postJson<PersonView>(base, { ...f, user })
        : putJson<PersonView>(`${base}/${id}`, { ...f, user }),
    onSuccess: async () => {
      setFields(EMPTY);
      setFilledFor(undefined);
      setEditing(undefined);
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });

  // An editor left open in the URL (a re-load remounts this panel) is filled from the store, or
  // closed when that person is not on this sheet.
  const [filledFor, setFilledFor] = useState<number | undefined>(undefined);
  useEffect(() => {
    if (editing === undefined || editing === filledFor || !people.data) return;
    const p = people.data.find((x) => x.id === editing);
    if (p) {
      setFields({ name: p.name, grade: p.grade });
      setFilledFor(p.id);
    } else {
      setEditing(undefined);
    }
  }, [editing, filledFor, people.data]); // eslint-disable-line react-hooks/exhaustive-deps

  const change = (f: Partial<Fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    save.reset();
  };

  const openEditor = (p: PersonView) => {
    save.reset();
    setFields({ name: p.name, grade: p.grade });
    setFilledFor(p.id);
    setEditing(p.id);
  };

  const cancel = () => {
    save.reset();
    setFields(EMPTY);
    setFilledFor(undefined);
    setEditing(undefined);
  };

  return (
    <section data-testid="people-panel">
      <h2>People</h2>
      <form
        data-testid="person-form"
        onSubmit={(e) => {
          e.preventDefault();
          save.reset();
          // The name is sent as typed; the server trims it and refuses a blank or taken one.
          save.mutate({ id: editing, f: fields });
        }}
      >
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
            onChange={(e) => change({ grade: e.target.value as Grade })}
          >
            {GRADES.map((g) => (
              <option key={g} value={g}>
                {g}
              </option>
            ))}
          </select>
        </label>{' '}
        <button type="submit" data-testid="person-form-submit" disabled={save.isPending}>
          {editing === undefined ? 'Add person' : 'Save person'}
        </button>
        {editing !== undefined && (
          <button type="button" data-testid="person-form-cancel" onClick={cancel}>
            Cancel
          </button>
        )}
        {save.isError && (
          <p role="alert" data-testid="person-form-error">
            {save.error instanceof HttpError && save.error.status === 409
              ? 'That name is already in use on this sheet.'
              : 'A person needs a name and a grade of A, B or C.'}
          </p>
        )}
      </form>
      <table data-testid="people-list">
        <thead>
          <tr>
            <th>Name</th>
            <th>Grade</th>
            <th />
            <PersonHead.Slot sheetId={sheetId} user={user} />
          </tr>
        </thead>
        <tbody>
          {(people.data ?? []).map((p) => (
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
              <PersonCells.Slot sheetId={sheetId} user={user} person={p} />
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 10, Component: People });
