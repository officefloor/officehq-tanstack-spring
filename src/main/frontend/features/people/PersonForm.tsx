import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson, putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { useSheetToday } from '../sheet/useSheet';
import { GRADES, gradeOn, peopleKey } from './usePeople';
import type { Grade, Person } from './usePeople';

/**
 * The person form: adds a person, or — given `editing` — saves that person's changes. Opening a
 * person's editor fills the form with their values (the form is keyed by who it edits) and
 * remembers the version of the person it loaded. When someone else has saved the person since,
 * the save is refused (412): the form shows its error and the person's current values, and holds
 * their current version, so the next save is judged against what is stored now.
 */
export function PersonForm({ sheetId, user, editing, onDone }: {
  sheetId: string;
  user: string;
  editing?: Person;
  onDone: () => void;
}) {
  const [name, setName] = useState(editing?.name ?? '');
  const today = useSheetToday(sheetId);
  // An editor opens on the grade the row shows: the one in force on the sheet's today.
  const [grade, setGrade] = useState<Grade>(editing ? gradeOn(editing, today) : 'A');
  // The date the grade is recorded from; blank takes the sheet's today. A save leaving the grade as
  // it is today, with this blank, records no grade. An add's grade applies from the beginning of time.
  const [gradeFrom, setGradeFrom] = useState('');
  const [version, setVersion] = useState(editing?.version);
  const queryClient = useQueryClient();
  const base = `/api/sheets/${encodeURIComponent(sheetId)}/people`;
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: { name: string; grade: Grade; gradeFrom: string | null; user: string }) =>
      editing
        ? putJson<Person>(`${base}/${editing.id}`, { ...body, version })
        : postJson<Person>(base, body),
    onError: async (error) => {
      if (!editing || !(error instanceof HttpError && error.status === 412)) return;
      // Someone else saved this person: show what is stored now (the error shows once it is read).
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      const current = queryClient.getQueryData<Person[]>(peopleKey(sheetId))?.find((p) => p.id === editing.id);
      if (current) {
        setName(current.name);
        setGrade(gradeOn(current, today));
        setGradeFrom('');
        setVersion(current.version);
      }
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      if (editing) {
        onDone();
      } else {
        setName('');
        setGradeFrom('');
      }
    },
  });

  return (
    <form
      data-testid="person-form"
      onSubmit={(e) => {
        e.preventDefault();
        // A blank name (400), one already in use on the sheet (409) or a save of a version someone
        // else has replaced (412) is refused by the server, which shows the form's error.
        submit({ name, grade, gradeFrom: gradeFrom.trim() === '' ? null : gradeFrom, user });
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
      <label>
        From{' '}
        <input
          type="date"
          data-testid="person-form-grade-from"
          value={gradeFrom}
          onChange={(e) => {
            setGradeFrom(e.target.value);
            save.reset();
          }}
        />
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
          {save.error instanceof HttpError && save.error.status === 412
            ? 'Someone else saved this person while you were editing. Their values are shown; save again to replace them.'
            : save.error instanceof HttpError && save.error.status === 409
              ? 'That name is already in use on this sheet.'
              : 'A person needs a name.'}
        </p>
      )}
    </form>
  );
}
