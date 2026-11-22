import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { GRADES } from '../people/people';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { sheetKey } from '../session/session';
import { gradesKey, gradesPath, useGrades, useSheetGrades } from './grades';
import type { GradeState } from './grades';

/**
 * The sheet's grades, a form to add one (one to three capital letters, not yet a grade) and a form to retire one. A retired grade may no longer be chosen for a person
 * (by the person form, the quick-add bar or an import); people already on it keep it.
 */
function Grades({ user, sheet }: { user: string; sheet: string }) {
  const states = useGrades(sheet);
  const grades = useSheetGrades(sheet);
  const queryClient = useQueryClient();
  const [grade, setGrade] = useState<string>(GRADES[0]);
  const [error, setError] = useState('');

  const once = useSubmitOnce();
  const retire = useMutation({
    onSettled: once.release,
    mutationFn: (g: string) =>
      postJson<GradeState[]>(`${gradesPath(sheet)}/${encodeURIComponent(g)}/retire`, { user }),
    onSuccess: (saved) => queryClient.setQueryData(gradesKey(sheet), saved),
    onError: () => setError('That grade could not be retired; it may already be retired.'),
  });

  const [code, setCode] = useState('');
  const add = useMutation({
    onSettled: once.release,
    mutationFn: (g: string) => postJson<GradeState[]>(gradesPath(sheet), { user, grade: g }),
    onSuccess: async (saved) => {
      queryClient.setQueryData(gradesKey(sheet), saved);
      setCode('');
      // a new grade shows in every grade list of the sheet: its rates, settings and figures
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheet) });
    },
    onError: () => setError('That grade could not be added; it may already be a grade.'),
  });

  const submitAdd = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const c = code.trim();
    if (!/^[A-Z]{1,3}$/.test(c)) {
      setError('A grade is one to three capital letters.');
      return;
    }
    if (grades.includes(c)) {
      setError(`Grade ${c} is already a grade.`);
      return;
    }
    if (!once.take()) return;
    add.mutate(c);
  };

  const [mergeFrom, setMergeFrom] = useState<string>(GRADES[0]);
  const [mergeInto, setMergeInto] = useState<string>(GRADES[1] ?? GRADES[0]);
  const [merged, setMerged] = useState<{ from: string; into: string; moved: number; seq: number } | null>(null);
  const [mergeSeq, setMergeSeq] = useState(0);
  const merge = useMutation({
    onSettled: once.release,
    mutationFn: (body: { from: string; into: string }) =>
      postJson<{ merged: number }>(`${gradesPath(sheet)}/merge`, { user, ...body }),
    onSuccess: async (r, body) => {
      // a merge moves grades, dues, totals and summaries across the sheet
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheet) });
      const seq = mergeSeq + 1;
      setMergeSeq(seq);
      setMerged({ ...body, moved: r.merged, seq });
    },
    onError: () => setError('Those grades could not be merged.'),
  });

  const submitMerge = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    setMerged(null);
    if (mergeFrom === mergeInto) {
      setError('A grade cannot be merged into itself.');
      return;
    }
    if (!once.take()) return;
    merge.mutate({ from: mergeFrom, into: mergeInto });
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    if ((states.data ?? []).some((g) => g.grade === grade && g.retired)) {
      setError(`Grade ${grade} is already retired.`);
      return;
    }
    if (!once.take()) return;
    retire.mutate(grade);
  };

  return (
    <section data-testid="grades-panel">
      <h2>Grades</h2>
      <ul>
        {(states.data ?? []).map((g) => (
          <li key={g.grade} data-testid={`grade-row-${g.grade}`}>
            {g.grade} — retired: <span data-testid="grade-retired">{g.retired ? 'yes' : 'no'}</span>
          </li>
        ))}
      </ul>
      <form onSubmit={submitAdd}>
        <input
          data-testid="grade-add-code"
          placeholder="Grade code"
          value={code}
          onChange={(e) => {
            setCode(e.target.value);
            setError('');
          }}
        />{' '}
        <button type="submit" data-testid="grade-add" disabled={add.isPending}>
          Add grade
        </button>
      </form>
      <form onSubmit={submit}>
        <select
          data-testid="grade-retire-select"
          value={grade}
          onChange={(e) => {
            setGrade(e.target.value);
            setError('');
          }}
        >
          {grades.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>{' '}
        <button type="submit" data-testid="grade-retire" disabled={retire.isPending}>
          Retire grade
        </button>
      </form>
      <form onSubmit={submitMerge}>
        Merge{' '}
        <select
          data-testid="grade-merge-from"
          value={mergeFrom}
          onChange={(e) => {
            setMergeFrom(e.target.value);
            setError('');
          }}
        >
          {grades.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>{' '}
        into{' '}
        <select
          data-testid="grade-merge-into"
          value={mergeInto}
          onChange={(e) => {
            setMergeInto(e.target.value);
            setError('');
          }}
        >
          {grades.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>{' '}
        <button type="submit" data-testid="grade-merge" disabled={merge.isPending}>
          Merge grade
        </button>
        {merged !== null && (
          <>
            {' '}
            <span data-testid="grade-merged">
              {merged.from} into {merged.into}: {merged.moved} moved (merge {merged.seq})
            </span>
          </>
        )}
      </form>
      {error && (
        <p role="alert" data-testid="grade-error">
          {error}
        </p>
      )}
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 5.5, Component: Grades });
