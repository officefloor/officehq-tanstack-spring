import { useEffect, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson, putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { EDITING_PARAM, GRADES, peopleKey, usePeople, type Grade, type Person } from './people';

// One form adds a person, or — with a person's editor open (`?person=<id>`) — saves that person.
// Opening the editor fills the form with the person's values and remembers the version it loaded;
// a save is refused (412) when someone else has saved the person since, and the form then shows
// the person's current values (and their version, so saving again goes through).
function PersonForm({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const people = usePeople(sheet);
  const [editing, setEditing] = useSearchParam(EDITING_PARAM, asString);
  const [name, setName] = useState('');
  const [grade, setGrade] = useState<Grade>('A');
  // the date a saved grade applies from; blank: the sheet's today
  const [gradeFrom, setGradeFrom] = useState('');
  const [version, setVersion] = useState<number | undefined>(undefined);

  const editingPerson = editing === '' ? undefined : people.data?.find((p) => String(p.id) === editing);
  useEffect(() => {
    if (editingPerson) {
      setName(editingPerson.name);
      setGrade(editingPerson.grade);
      setGradeFrom('');
      setVersion(editingPerson.version);
    }
    // fill once per opened person, not on every re-read of the list
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [editingPerson?.id]);

  const base = `/api/sheets/${encodeURIComponent(sheet)}/people`;
  const submitOnce = useSubmitOnce();
  const save = useMutation({
    mutationFn: (body: { name: string; grade: Grade; version?: number; gradeFrom?: string }) => {
      if (body.name.trim() === '') return Promise.reject(new Error('name required'));
      return editingPerson
        ? putJson<Person>(`${base}/${editingPerson.id}`, body)
        : postJson<Person>(base, body);
    },
    onError: async (error) => {
      if (!(error instanceof HttpError && error.status === 412) || !editingPerson) return;
      // someone else saved this person: show what the store holds now
      await qc.invalidateQueries({ queryKey: peopleKey(sheet) });
      const current = qc.getQueryData<Person[]>(peopleKey(sheet))?.find((p) => p.id === editingPerson.id);
      if (current) {
        setName(current.name);
        setGrade(current.grade);
        setVersion(current.version);
      }
    },
    onSuccess: async () => {
      setName('');
      setGrade('A');
      setGradeFrom('');
      setVersion(undefined);
      setEditing(undefined);
      await qc.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
  });

  const close = () => {
    save.reset();
    setName('');
    setGrade('A');
    setVersion(undefined);
    setEditing(undefined);
  };

  return (
    <form
      data-testid="person-form"
      onSubmit={(e) => {
        e.preventDefault();
        submitOnce(() => {
          save.reset();
          return save.mutateAsync(editingPerson ? { name, grade, version, gradeFrom } : { name, grade });
        });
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
      <label>
        Grade from{' '}
        <input
          data-testid="person-form-grade-from"
          type="date"
          value={gradeFrom}
          onChange={(e) => {
            setGradeFrom(e.target.value);
            save.reset();
          }}
        />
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
          {save.error instanceof HttpError && save.error.status === 412
            ? 'Someone else saved this person meanwhile; the form now shows their current values.'
            : save.error instanceof HttpError && save.error.status === 409
              ? 'That name is already in use on this sheet.'
              : 'Enter a name.'}
        </span>
      )}
    </form>
  );
}

export const contribution = HomePage.fill({ order: 10, Component: PersonForm });
