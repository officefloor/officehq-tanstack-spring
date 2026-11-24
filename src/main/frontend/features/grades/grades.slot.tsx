import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { gradesKey, useGradeCodes, useGrades } from './grades';
import type { Grade } from './grades';

/** The grades, the adding of one (a code of one to three capital letters not yet a grade) and the
 *  retiring of one: a retired grade stays with the people on it, but can no
 *  longer be chosen for a new person or in an edit. Retiring a grade already retired is refused.
 *  A steward may also merge one grade into another: everyone on it today is given the other,
 *  retroactively (every record of theirs on the merged grade becomes the other). */
function Grades({ sheetId, user }: { sheetId: string; user: string }) {
  const gradeCodes = useGradeCodes(sheetId);
  const grades = useGrades(sheetId).data ?? [];
  const [grade, setGrade] = useState<string>('A');
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const retire = useMutation({
    mutationFn: (g: string) =>
      postJson<Grade[]>(`/api/sheets/${encodeURIComponent(sheetId)}/grades/retire`, { user, grade: g }),
    onSuccess: (list) => queryClient.setQueryData(gradesKey(sheetId), list),
    onError: () => setError('That grade could not be retired.'),
  });

  const [code, setCode] = useState('');
  const add = useMutation({
    mutationFn: (g: string) =>
      postJson<Grade[]>(`/api/sheets/${encodeURIComponent(sheetId)}/grades`, { user, grade: g }),
    onSuccess: (list) => {
      queryClient.setQueryData(gradesKey(sheetId), list);
      setCode('');
    },
    onError: () => setError('That grade could not be added: enter one to three capital letters not yet a grade.'),
  });

  const submitAdd = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    once(() => add.mutateAsync(code));
  };

  const [mergeFrom, setMergeFrom] = useState<string>('A');
  const [mergeInto, setMergeInto] = useState<string>('B');
  const [merged, setMerged] = useState<number | null>(null);
  const merge = useMutation({
    mutationFn: (v: { from: string; into: string }) =>
      postJson<{ changed: number }>(`/api/sheets/${encodeURIComponent(sheetId)}/grades/merge`, { user, ...v }),
    onSuccess: async (r) => {
      // Everyone given the other grade moves every figure on the sheet: re-read it all.
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
      setMerged(r.changed);
    },
    onError: () => setError('That grade could not be merged.'),
  });

  const submitMerge = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    setMerged(null);
    once(() => merge.mutateAsync({ from: mergeFrom, into: mergeInto }));
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    once(() => retire.mutateAsync(grade));
  };

  return (
    <section data-testid="grades-panel">
      <h2>Grades</h2>
      <table>
        <tbody>
          {grades.map((g) => (
            <tr key={g.grade} data-testid={`grade-row-${g.grade}`}>
              <td data-testid="grade-code">{g.grade}</td>
              <td data-testid="grade-retired">{g.retired ? 'yes' : 'no'}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <form onSubmit={submitAdd}>
        <input
          data-testid="grade-add-code"
          value={code}
          placeholder="New grade"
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
          {gradeCodes.map((g) => (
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
        Merge grade{' '}
        <select
          data-testid="grade-merge-from"
          value={mergeFrom}
          onChange={(e) => {
            setMergeFrom(e.target.value);
            setError('');
          }}
        >
          {gradeCodes.map((g) => (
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
          {gradeCodes.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>{' '}
        <button type="submit" data-testid="grade-merge" disabled={merge.isPending}>
          Merge
        </button>
        {merged !== null && (
          <span>
            {' '}Changed <span data-testid="grade-merged">{merged}</span>
          </span>
        )}
      </form>
      {error && (
        <span role="alert" data-testid="grade-error">
          {error}
        </span>
      )}
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 7.25, Component: Grades });
