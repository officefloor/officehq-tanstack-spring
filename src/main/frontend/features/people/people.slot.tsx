import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnHeads, PersonColumns, PersonDetail } from '../../slots/defs/personColumns';
import { HttpError, getJson, postJson, putJson } from '../../api/http';
import { useSubmitOnce } from '../../query/submitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { GRADES, peopleKey, usePeople, useShowRetired } from './people';
import type { Person } from './people';

// The people on the sheet: one form that adds a person, or — once a person's editor is opened —
// saves that person; and the list of everyone, in the order they were added (retired people only
// when "show retired" is on).
function People() {
  const [sheet] = useCurrentSheet();
  const [showRetired, setShowRetired] = useShowRetired();
  // a fresh form (nothing typed, no editor open, no old error) for each sheet loaded; the
  // show-retired box belongs to the screen, so loading a sheet leaves it as it is
  return (
    <>
      <label>
        <input
          type="checkbox"
          data-testid="show-retired"
          checked={showRetired}
          onChange={(e) => setShowRetired(e.target.checked)}
        />{' '}
        Show retired
      </label>
      <PeoplePanel key={sheet} />
    </>
  );
}

type Form = { name: string; grade: string };
const EMPTY: Form = { name: '', grade: 'A' };

function PeoplePanel() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const people = usePeople();
  const [showRetired] = useShowRetired();
  const queryClient = useQueryClient();
  const [form, setForm] = useState<Form>(EMPTY);
  // the person whose editor is open, and the version of them it loaded
  const [editing, setEditing] = useState<{ id: number; version: number } | null>(null);

  const save = useMutation({
    mutationFn: async (v: { editing: { id: number; version: number } | null } & Form) => {
      const base = `/api/sheets/${encodeURIComponent(sheet)}/people`;
      const body = { name: v.name.trim(), grade: v.grade, by: user };
      if (v.editing === null) return postJson<Person>(base, body);
      try {
        return await putJson<Person>(`${base}/${v.editing.id}`, { ...body, version: v.editing.version });
      } catch (e) {
        if (e instanceof HttpError && e.status === 412) {
          // someone else saved this person since the editor loaded them: re-read the sheet's people
          // (before the error shows) and put their current values in the form
          const now = await getJson<Person[]>(base);
          queryClient.setQueryData(peopleKey(sheet), now);
          const current = now.find((p) => p.id === v.editing!.id);
          if (current) {
            setEditing({ id: current.id, version: current.version });
            setForm({ name: current.name, grade: current.grade });
          }
        }
        throw e;
      }
    },
    onSuccess: async () => {
      setForm(EMPTY);
      setEditing(null);
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
  });
  const submitSave = useSubmitOnce(save);

  if (!user || !sheet) return null;

  const change = (patch: Partial<Form>) => {
    setForm((f) => ({ ...f, ...patch }));
    save.reset();
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitSave({ editing, ...form });
  };

  const openEditor = (p: Person) => {
    save.reset();
    setEditing({ id: p.id, version: p.version });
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
            {save.error instanceof HttpError && save.error.status === 412
              ? 'Someone else saved this person meanwhile; the form now shows their current values.'
              : save.error instanceof HttpError && save.error.status === 409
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
        {(people.data ?? []).filter((p) => showRetired || !p.retired).map((p) => (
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
