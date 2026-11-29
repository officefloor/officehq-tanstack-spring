import { useEffect, useRef, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson, putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { tagsKey } from '../claims/claims';
import { useGrades, EDITING_PARAM, onEditOpened, peopleKey, usePeople, type Grade, type Person } from './people';

// One form adds a person, or — with a person's editor open (`?person=<id>`) — saves that person.
// Opening the editor fills the form with the person's values and remembers the version it loaded;
// a save is refused (412) when someone else has saved the person since, and the form then shows
// the person's current values (and their version, so saving again goes through).
function PersonForm({ sheet }: { sheet: string }) {
  const grades = useGrades(sheet);
  const qc = useQueryClient();
  const people = usePeople(sheet);
  const [editing, setEditing] = useSearchParam(EDITING_PARAM, asString);
  const [name, setName] = useState('');
  const [grade, setGrade] = useState<Grade>('A');
  // the date a saved grade applies from; blank: the sheet's today
  const [gradeFrom, setGradeFrom] = useState('');
  // the person's own terms in days; blank: none
  const [terms, setTerms] = useState('');
  // the date saved terms apply from; blank: from the beginning of time
  const [termsFrom, setTermsFrom] = useState('');
  // the person's contact; blank: none
  const [contact, setContact] = useState('');
  // the person's tags, comma separated; blank: none
  const [tags, setTags] = useState('');
  const [version, setVersion] = useState<number | undefined>(undefined);

  const editingPerson = editing === '' ? undefined : people.data?.find((p) => String(p.id) === editing);
  useEffect(() => {
    if (editingPerson) {
      setName(editingPerson.name);
      setGrade(editingPerson.grade);
      setGradeFrom('');
        setTermsFrom('');
      setTerms(editingPerson.terms === null || editingPerson.terms === undefined ? '' : String(editingPerson.terms));
      setContact(editingPerson.contact ?? '');
      setTags((editingPerson.tags ?? []).join(', '));
      setVersion(editingPerson.version);
    }
    // fill once per opened person, not on every re-read of the list
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [editingPerson?.id]);

  // the editor open now, read when a save settles: another person's editor opened while a save was on its way is
  // left as it is
  const openNow = useRef(editing);
  openNow.current = editing;

  const base = `/api/sheets/${encodeURIComponent(sheet)}/people`;
  const submitOnce = useSubmitOnce();
  const save = useMutation({
    mutationFn: (body: { name: string; grade: Grade; version?: number; gradeFrom?: string; terms: string; termsFrom?: string; contact: string; tags: string }) => {
      if (body.name.trim() === '') return Promise.reject(new Error('name required'));
      return editingPerson
        ? putJson<Person>(`${base}/${editingPerson.id}`, body)
        : postJson<Person>(base, body);
    },
    onError: async (error) => {
      if (error instanceof HttpError && error.status === 400 && editingPerson) {
        // a save refused for its input (terms that are not a number of days) writes nothing and closes the
        // editor, the refusal still showing, so the form is back to adding a person
        setName('');
        setGrade('A');
        setGradeFrom('');
        setTermsFrom('');
        setTerms('');
        setContact('');
    setTags('');
        setTags('');
      setTags('');
        setVersion(undefined);
        setEditing(undefined);
        return;
      }
      if (!(error instanceof HttpError && error.status === 412) || !editingPerson) return;
      // someone else saved this person: show what the store holds now
      await qc.invalidateQueries({ queryKey: peopleKey(sheet) });
      const current = qc.getQueryData<Person[]>(peopleKey(sheet))?.find((p) => p.id === editingPerson.id);
      if (current) {
        setName(current.name);
        setGrade(current.grade);
        setTerms(current.terms === null || current.terms === undefined ? '' : String(current.terms));
        setContact(current.contact ?? '');
        setTags((current.tags ?? []).join(', '));
        setVersion(current.version);
      }
    },
    onSuccess: async (saved) => {
      if (openNow.current !== '' && openNow.current !== String(saved.id)) {
        // the user has moved on to another person's editor meanwhile: keep it open
        await qc.invalidateQueries({ queryKey: peopleKey(sheet) });
        return;
      }
      setName('');
      setGrade('A');
      setGradeFrom('');
        setTermsFrom('');
      setTerms('');
      setContact('');
    setTags('');
      setTags('');
      setVersion(undefined);
      setEditing(undefined);
      await Promise.all([
        qc.invalidateQueries({ queryKey: peopleKey(sheet) }),
        qc.invalidateQueries({ queryKey: tagsKey(sheet) }),
      ]);
    },
  });

  // Edit pressed again for the person already open (say after a refused save): fill the form afresh from the store
  const editingRef = useRef(editingPerson);
  editingRef.current = editingPerson;
  const resetSave = useRef(save.reset);
  resetSave.current = save.reset;
  useEffect(
    () =>
      onEditOpened((personId) => {
        const open = editingRef.current;
        if (!open || open.id !== personId) return;
        resetSave.current();
        setName(open.name);
        setGrade(open.grade);
        setGradeFrom('');
        setTermsFrom('');
        setTerms(open.terms === null || open.terms === undefined ? '' : String(open.terms));
        setContact(open.contact ?? '');
        setTags((open.tags ?? []).join(', '));
        setVersion(open.version);
      }),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [],
  );

  const close = () => {
    save.reset();
    setName('');
    setGrade('A');
    setGradeFrom('');
        setTermsFrom('');
    setTerms('');
    setContact('');
    setTags('');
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
          return save.mutateAsync(editingPerson ? { name, grade, version, gradeFrom, terms, termsFrom, contact, tags } : { name, grade, terms, contact, tags });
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
          {grades.map((g) => (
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
      <label>
        Terms (days){' '}
        <input
          data-testid="person-form-terms"
          inputMode="numeric"
          value={terms}
          onChange={(e) => {
            setTerms(e.target.value);
            save.reset();
          }}
        />
      </label>{' '}
      <label>
        Terms from{' '}
        <input
          data-testid="person-form-terms-from"
          type="date"
          value={termsFrom}
          onChange={(e) => {
            setTermsFrom(e.target.value);
            save.reset();
          }}
        />
      </label>{' '}
      <label>
        Contact{' '}
        <input
          data-testid="person-form-contact"
          value={contact}
          onChange={(e) => {
            setContact(e.target.value);
            save.reset();
          }}
        />
      </label>{' '}
      <label>
        Tags{' '}
        <input
          data-testid="person-form-tags"
          placeholder="Tags, comma separated"
          value={tags}
          onChange={(e) => {
            setTags(e.target.value);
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
              ? 'That name or contact is already in use on this sheet or its tree (a clashing person must be renamed).'
              : save.error instanceof HttpError && save.error.status === 400
                ? 'Enter a name, and terms as a whole number of days (or leave them blank).'
                : 'Enter a name.'}
        </span>
      )}
    </form>
  );
}

export const contribution = HomePage.fill({ order: 10, Component: PersonForm });
