import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { GRADES, gradesKey, useGradeRows, type GradeRow } from '../people/people';

// The sheet's grades, each with whether it is retired, and the actions that add one, retire one and merge one into
// another. A grade added is a code of one to three capital letters not yet a grade of the sheet; it then appears in
// every grade select and table. A retired grade cannot be chosen for a new person or in an edit; people already on it
// keep it.
function Grades({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const grades = useGradeRows(sheet);
  const [code, setCode] = useState('');
  const [grade, setGrade] = useState('A');
  const [from, setFrom] = useState('A');
  const [into, setInto] = useState('B');

  const submitOnce = useSubmitOnce();
  // Adds a grade: the code typed, trimmed; refused unless it is one to three capital letters not yet a grade.
  const add = useMutation({
    mutationFn: (g: string) => {
      const trimmed = g.trim();
      if (!/^[A-Z]{1,3}$/.test(trimmed)) return Promise.reject(new Error('a grade is one to three capital letters'));
      return postJson<GradeRow>(`/api/sheets/${encodeURIComponent(sheet)}/grades`, { grade: trimmed });
    },
    onSuccess: async () => {
      setCode('');
      await qc.invalidateQueries({ queryKey: gradesKey(sheet) });
    },
  });
  const retire = useMutation({
    mutationFn: (g: string) =>
      postJson<GradeRow>(`/api/sheets/${encodeURIComponent(sheet)}/grades/retire`, { grade: g }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: gradesKey(sheet) });
    },
  });
  // Merges one grade into another: everyone on the first (in force today) is given the other from the sheet's
  // today, as the person form would, and then, retroactively, every grade record of theirs on the first becomes the
  // other (so all their claims, whatever their date, use the other's rates). Shows how many were changed; the count is cleared while a new press runs.
  const merge = useMutation({
    mutationFn: (body: { from: string; into: string }) =>
      postJson<{ changed: number }>(`/api/sheets/${encodeURIComponent(sheet)}/grades/merge`, body),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const codes = grades.data ? grades.data.map((g) => g.grade) : GRADES;
  const options = codes.map((g) => (
    <option key={g} value={g}>
      {g}
    </option>
  ));
  const resetAll = () => {
    add.reset();
    retire.reset();
    merge.reset();
  };

  return (
    <section data-testid="grades">
      <h2>Grades</h2>
      <ul data-testid="grade-list">
        {(grades.data ?? []).map((g) => (
          <li key={g.grade} data-testid={`grade-row-${g.grade}`}>
            <span data-testid="grade-code">{g.grade}</span>{' '}
            retired: <span data-testid="grade-retired">{g.retired ? 'yes' : 'no'}</span>
          </li>
        ))}
      </ul>
      <form
        data-testid="grade-add-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            resetAll();
            return add.mutateAsync(code);
          });
        }}
      >
        <label>
          New grade{' '}
          <input
            data-testid="grade-add-code"
            value={code}
            placeholder="1-3 capital letters"
            onChange={(e) => {
              setCode(e.target.value);
              add.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="grade-add" disabled={add.isPending}>
          Add grade
        </button>
      </form>
      <form
        data-testid="grade-retire-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            resetAll();
            return retire.mutateAsync(grade);
          });
        }}
      >
        <select
          data-testid="grade-retire-select"
          value={grade}
          onChange={(e) => {
            setGrade(e.target.value);
            retire.reset();
          }}
        >
          {options}
        </select>{' '}
        <button type="submit" data-testid="grade-retire" disabled={retire.isPending}>
          Retire grade
        </button>
        {(add.isError || retire.isError || merge.isError) && (
          <span data-testid="grade-error" role="alert">
            {' '}
            {add.isError
              ? 'The grade could not be added: a grade is one to three capital letters, not yet a grade.'
              : merge.isError
                ? 'The grade could not be merged: only a steward merges, into a different grade.'
                : 'That grade is already retired.'}
          </span>
        )}
      </form>
      <p data-testid="grade-merge-form">
        <label>
          Merge grade{' '}
          <select
            data-testid="grade-merge-from"
            value={from}
            onChange={(e) => {
              setFrom(e.target.value);
              merge.reset();
            }}
          >
            {options}
          </select>
        </label>{' '}
        <label>
          into{' '}
          <select
            data-testid="grade-merge-into"
            value={into}
            onChange={(e) => {
              setInto(e.target.value);
              merge.reset();
            }}
          >
            {options}
          </select>
        </label>{' '}
        <button
          type="button"
          data-testid="grade-merge"
          disabled={merge.isPending}
          onClick={() =>
            submitOnce(() => {
              resetAll();
              return merge.mutateAsync({ from, into });
            })
          }
        >
          Merge
        </button>
        {merge.isSuccess && (
          <>
            {' '}Changed: <strong data-testid="grade-merged">{merge.data.changed}</strong>
          </>
        )}
      </p>
    </section>
  );
}

export const contribution = HomePage.fill({ order: 6, Component: Grades });
