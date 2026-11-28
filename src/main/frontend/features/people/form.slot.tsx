import { useEffect, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson, putJson } from '../../api/http';
import { HomePage } from '../../slots/defs/homePage';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { EDITING_PARAM, GRADES, peopleKey, usePeople, type Grade, type Person } from './people';

// One form adds a person, or — with a person's editor open (`?person=<id>`) — saves that person.
// Opening the editor fills the form with the person's values.
function PersonForm({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const people = usePeople(sheet);
  const [editing, setEditing] = useSearchParam(EDITING_PARAM, asString);
  const [name, setName] = useState('');
  const [grade, setGrade] = useState<Grade>('A');

  const editingPerson = editing === '' ? undefined : people.data?.find((p) => String(p.id) === editing);
  useEffect(() => {
    if (editingPerson) {
      setName(editingPerson.name);
      setGrade(editingPerson.grade);
    }
    // fill once per opened person, not on every re-read of the list
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [editingPerson?.id]);

  const base = `/api/sheets/${encodeURIComponent(sheet)}/people`;
  const save = useMutation({
    mutationFn: (body: { name: string; grade: Grade }) => {
      if (body.name.trim() === '') return Promise.reject(new Error('name required'));
      return editingPerson
        ? putJson<Person>(`${base}/${editingPerson.id}`, body)
        : postJson<Person>(base, body);
    },
    onSuccess: async () => {
      setName('');
      setGrade('A');
      setEditing(undefined);
      await qc.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
  });

  const close = () => {
    save.reset();
    setName('');
    setGrade('A');
    setEditing(undefined);
  };

  return (
    <form
      data-testid="person-form"
      onSubmit={(e) => {
        e.preventDefault();
        save.reset();
        save.mutate({ name, grade });
      }}
    >
      <h2>{editingPerson ? `Edit ${editingPerson.name}` : 'Add a person'}</h2>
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
        {editingPerson ? 'Save' : 'Add'}
      </button>
      {editingPerson && (
        <button type="button" data-testid="person-form-cancel" onClick={close}>
          Cancel
        </button>
      )}
      {save.isError && (
        <span data-testid="person-form-error" role="alert">
          {save.error instanceof HttpError && save.error.status === 409
            ? 'That name is already in use on this sheet.'
            : 'Enter a name.'}
        </span>
      )}
    </form>
  );
}

export const contribution = HomePage.fill({ order: 10, Component: PersonForm });
