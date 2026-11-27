import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnHeads, PersonColumns, PersonDetail } from '../../slots/defs/personColumns';
import { HttpError, postJson, putJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { GRADES, peopleKey, usePeople } from './people';
import type { Person } from './people';

// The people on the sheet: one form that adds a person, or — once a person's editor is opened —
// saves that person; and the list of everyone, in the order they were added.
function People() {
  const [sheet] = useCurrentSheet();
  // a fresh form (nothing typed, no editor open, no old error) for each sheet loaded
  return <PeoplePanel key={sheet} />;
}

type Form = { name: string; grade: string };
const EMPTY: Form = { name: '', grade: 'A' };

function PeoplePanel() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const people = usePeople();
  const queryClient = useQueryClient();
  const [form, setForm] = useState<Form>(EMPTY);
  const [editing, setEditing] = useState<number | null>(null);

  const save = useMutation({
    mutationFn: (v: { id: number | null } & Form) => {
      const base = `/api/sheets/${encodeURIComponent(sheet)}/people`;
      const body = { name: v.name.trim(), grade: v.grade, by: user };
      return v.id === null ? postJson<Person>(base, body) : putJson<Person>(`${base}/${v.id}`, body);
    },
    onSuccess: async () => {
      setForm(EMPTY);
      setEditing(null);
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
  });

  if (!user || !sheet) return null;

  const change = (patch: Partial<Form>) => {
    setForm((f) => ({ ...f, ...patch }));
    save.reset();
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    save.reset();
    save.mutate({ id: editing, ...form });
  };

  const openEditor = (p: Person) => {
    save.reset();
    setEditing(p.id);
    setForm({ name: p.name, grade: p.grade });
  };

  const cancel = () => {
    save.reset();
    setEditing(null);
    setForm(EMPTY);
  };

  return (
    <section data-testid="people">
      <h2>People</h2>
      <form onSubmit={submit} data-testid="person-form">
        <input
          data-testid="person-form-name"
          placeholder="Name"
          value={form.name}
          onChange={(e) => change({ name: e.target.value })}
        />
        <select
          data-testid="person-form-grade"
          value={form.grade}
          onChange={(e) => change({ grade: e.target.value })}
        >
          {GRADES.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>
        <button type="submit" data-testid="person-form-submit" disabled={save.isPending}>
          {editing === null ? 'Add person' : 'Save'}
        </button>
        {editing !== null && (
          <button type="button" data-testid="person-form-cancel" onClick={cancel}>
            Cancel
          </button>
        )}
        {save.isError && (
          <span data-testid="person-form-error">
            {save.error instanceof HttpError && save.error.status === 409
              ? 'That name is already in use on this sheet.'
              : 'Enter a name and a grade (A, B or C).'}
          </span>
        )}
      </form>
      <table data-testid="people-list">
        <thead>
          <tr>
            <th>Name</th>
            <th>Grade</th>
            <PersonColumnHeads.Slot />
            <th />
          </tr>
        </thead>
        {(people.data ?? []).map((p) => (
          // one body per person: their row, and under it what features show for them (inside the
          // person's row element, so it belongs to that person)
          <tbody key={p.id} data-testid={`person-row-${p.id}`}>
            <tr>
              <td data-testid="person-name">{p.name}</td>
              <td data-testid="person-grade">{p.grade}</td>
              <PersonColumns.Slot person={p} />
              <td>
                <button type="button" data-testid={`person-edit-${p.id}`} onClick={() => openEditor(p)}>
                  Edit
                </button>
              </td>
            </tr>
            <tr>
              <td colSpan={100}>
                <PersonDetail.Slot person={p} />
              </td>
            </tr>
          </tbody>
        ))}
      </table>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 10, Component: People });
