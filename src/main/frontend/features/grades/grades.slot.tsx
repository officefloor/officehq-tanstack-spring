import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';

/** A grade of the sheet and whether it is retired. */
export type GradeRow = { grade: string; retired: boolean };

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
const gradesKey = (sheet: string) => ['sheet', sheet, 'grades'] as const;

// The sheet's grades, each with whether it is retired, and the action that retires one. A retired grade cannot be
// chosen for a new person or in an edit; people already on it keep it.
function Grades({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const grades = useQuery({
    queryKey: gradesKey(sheet),
    queryFn: () => getJson<GradeRow[]>(`/api/sheets/${encodeURIComponent(sheet)}/grades`),
  });
  const [grade, setGrade] = useState('A');
  const [from, setFrom] = useState('A');
  const [into, setInto] = useState('B');

  const submitOnce = useSubmitOnce();
  const retire = useMutation({
    mutationFn: (g: string) =>
      postJson<GradeRow>(`/api/sheets/${encodeURIComponent(sheet)}/grades/retire`, { grade: g }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: gradesKey(sheet) });
    },
  });
  // Merges one grade into another: everyone on the first (in force today) is given the other from the sheet's
  // today, as the person form would. Shows how many were changed; the count is cleared while a new press runs.
  const merge = useMutation({
    mutationFn: (body: { from: string; into: string }) =>
      postJson<{ changed: number }>(`/api/sheets/${encodeURIComponent(sheet)}/grades/merge`, body),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const options = (grades.data ?? [{ grade: 'A' }, { grade: 'B' }, { grade: 'C' }]).map((g) => (
    <option key={g.grade} value={g.grade}>
      {g.grade}
    </option>
  ));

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
        data-testid="grade-retire-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            retire.reset();
            merge.reset();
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
          {(grades.data ?? [{ grade: 'A' }, { grade: 'B' }, { grade: 'C' }]).map((g) => (
            <option key={g.grade} value={g.grade}>
              {g.grade}
            </option>
          ))}
        </select>{' '}
        <button type="submit" data-testid="grade-retire" disabled={retire.isPending}>
          Retire grade
        </button>
        {(retire.isError || merge.isError) && (
          <span data-testid="grade-error" role="alert">
            {' '}
            {merge.isError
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
              merge.reset();
              retire.reset();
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
