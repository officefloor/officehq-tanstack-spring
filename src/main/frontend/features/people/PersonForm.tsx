import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson, putJson } from '../../api/http';
import { GRADES, peopleKey } from './usePeople';
import type { Grade, Person } from './usePeople';

/**
 * The person form: adds a person, or — given `editing` — saves that person's changes. Opening a
 * person's editor fills the form with their values (the form is keyed by who it edits).
 */
export function PersonForm({ sheetId, user, editing, onDone }: {
  sheetId: string;
  user: string;
  editing?: Person;
  onDone: () => void;
}) {
  const [name, setName] = useState(editing?.name ?? '');
  const [grade, setGrade] = useState<Grade>(editing?.grade ?? 'A');
  const queryClient = useQueryClient();
  const base = `/api/sheets/${encodeURIComponent(sheetId)}/people`;
  const save = useMutation({
    mutationFn: (body: { name: string; grade: Grade; user: string }) =>
      editing ? putJson<Person>(`${base}/${editing.id}`, body) : postJson<Person>(base, body),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      if (editing) {
        onDone();
      } else {
        setName('');
      }
    },
  });

  return (
    <form
      data-testid="person-form"
      onSubmit={(e) => {
        e.preventDefault();
        save.reset();
        // A blank name (400) or one already in use on the sheet (409) is refused by the server,
        // which shows the form's error.
        save.mutate({ name, grade, user });
      }}
    >
      <h3>{editing ? 'Edit person' : 'Add a person'}</h3>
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
        {editing ? 'Save' : 'Add'}
      </button>
      {editing && (
        <>
          {' '}
          <button type="button" data-testid="person-form-cancel" onClick={onDone}>
            Cancel
          </button>
        </>
      )}
      {save.isError && (
        <p role="alert" data-testid="person-form-error">
          {save.error instanceof HttpError && save.error.status === 409
            ? 'That name is already in use on this sheet.'
            : 'A person needs a name.'}
        </p>
      )}
    </form>
  );
}
