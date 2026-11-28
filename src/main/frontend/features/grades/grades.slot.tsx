import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../query/submitOnce';
import { HomeMain } from '../../slots/defs/homeMain';
import { postJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { GRADES, gradesKey, useGradeRows } from '../people/people';
import type { GradeRow } from '../people/people';

// Grades: the sheet's grades (A, B and C, then those added, in the order added) and whether each is
// retired. A grade can be added: a code of one to three capital letters (trimmed) not yet a grade on
// the sheet; anything else is refused. A retired grade cannot be chosen for a new
// person or in an edit (by the person form, the quick-add bar's default grade, which then falls back
// to A, or an import); people already on it keep it. Retiring a grade already retired is refused.
// A steward can merge a grade into another: everyone on the merged grade today is given the other from
// the sheet's today, as the person form would; the same grade twice, or anyone else, is refused.

type MergeResult = { merged: number };

function Grades() {
  const [sheet] = useCurrentSheet();
  // a fresh form (nothing chosen, no old error) for each sheet loaded
  return <GradesPanel key={sheet} />;
}

function GradesPanel() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [grade, setGrade] = useState<string>(GRADES[0]);
  const grades = useGradeRows();
  const codes: readonly string[] = grades.data ? grades.data.map((g) => g.grade) : GRADES;

  const [code, setCode] = useState('');
  const add = useMutation({
    mutationFn: (g: string) =>
      postJson<GradeRow[]>(`/api/sheets/${encodeURIComponent(sheet)}/grades`, { grade: g, by: user }),
    onSuccess: (rows) => {
      queryClient.setQueryData(gradesKey(sheet), rows);
      setCode('');
    },
  });
  const submitAdd = useSubmitOnce(add);

  const retire = useMutation({
    mutationFn: (g: string) =>
      postJson<GradeRow[]>(`/api/sheets/${encodeURIComponent(sheet)}/grades/retire`, { grade: g, by: user }),
    onSuccess: (rows) => {
      queryClient.setQueryData(gradesKey(sheet), rows);
    },
  });
  const submitRetire = useSubmitOnce(retire);

  const [mergeFrom, setMergeFrom] = useState<string>(GRADES[0]);
  const [mergeInto, setMergeInto] = useState<string>(GRADES[1]);
  const merge = useMutation({
    mutationFn: (v: { from: string; into: string }) =>
      postJson<MergeResult>(`/api/sheets/${encodeURIComponent(sheet)}/grades/merge`, { ...v, by: user }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const submitMerge = useSubmitOnce(merge);

  if (!user || !sheet) return null;

  const submitAddForm = (e: FormEvent) => {
    e.preventDefault();
    retire.reset();
    merge.reset();
    // a code that is not one to three capital letters is refused by the server, which writes nothing
    submitAdd(code.trim());
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    add.reset();
    merge.reset();
    submitRetire(grade);
  };

  const submitMergeForm = (e: FormEvent) => {
    e.preventDefault();
    add.reset();
    retire.reset();
    submitMerge({ from: mergeFrom, into: mergeInto });
  };

  return (
    <section data-testid="grades">
      <h2>Grades</h2>
      <form onSubmit={submitAddForm} data-testid="grade-add-form">
        <input
          data-testid="grade-add-code"
          value={code}
          placeholder="Code (1 to 3 capital letters)"
          onChange={(e) => {
            setCode(e.target.value);
            add.reset();
          }}
        />
        <button type="submit" data-testid="grade-add" disabled={add.isPending}>
          Add grade
        </button>
        {add.isError && <span data-testid="grade-error">That grade cannot be added.</span>}
      </form>
      <form onSubmit={submit} data-testid="grade-retire-form">
        <select
          data-testid="grade-retire-select"
          value={grade}
          onChange={(e) => {
            setGrade(e.target.value);
            retire.reset();
          }}
        >
          {codes.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>
        <button type="submit" data-testid="grade-retire" disabled={retire.isPending}>
          Retire grade
        </button>
        {retire.isError && <span data-testid="grade-error">That grade is already retired.</span>}
      </form>
      <form onSubmit={submitMergeForm} data-testid="grade-merge-form">
        <select
          data-testid="grade-merge-from"
          value={mergeFrom}
          onChange={(e) => {
            setMergeFrom(e.target.value);
            merge.reset();
          }}
        >
          {codes.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>
        {' into '}
        <select
          data-testid="grade-merge-into"
          value={mergeInto}
          onChange={(e) => {
            setMergeInto(e.target.value);
            merge.reset();
          }}
        >
          {codes.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>
        <button type="submit" data-testid="grade-merge" disabled={merge.isPending}>
          Merge grade
        </button>
        {merge.isSuccess && (
          <span>
            {' '}Changed <strong data-testid="grade-merged">{merge.data.merged}</strong>
          </span>
        )}
        {merge.isError && <span data-testid="grade-error">That merge was refused.</span>}
      </form>
      <table data-testid="grade-rows">
        <thead>
          <tr>
            <th>Grade</th>
            <th>Retired</th>
          </tr>
        </thead>
        <tbody>
          {(grades.data ?? []).map((g) => (
            <tr key={g.grade} data-testid={`grade-row-${g.grade}`}>
              <td data-testid="grade-code">{g.grade}</td>
              <td data-testid="grade-retired">{g.retired ? 'yes' : 'no'}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 7.65, Component: Grades });
