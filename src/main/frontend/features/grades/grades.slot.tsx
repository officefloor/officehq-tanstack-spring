import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { GRADES } from '../people/people';
import { gradesKey, useGrades } from './grades';
import type { Grade } from './grades';

/** The grades and the retiring of one: a retired grade stays with the people on it, but can no
 *  longer be chosen for a new person or in an edit. Retiring a grade already retired is refused. */
function Grades({ sheetId, user }: { sheetId: string; user: string }) {
  const grades = useGrades(sheetId).data ?? [];
  const [grade, setGrade] = useState<string>(GRADES[0]);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const retire = useMutation({
    mutationFn: (g: string) =>
      postJson<Grade[]>(`/api/sheets/${encodeURIComponent(sheetId)}/grades/retire`, { user, grade: g }),
    onSuccess: (list) => queryClient.setQueryData(gradesKey(sheetId), list),
    onError: () => setError('That grade could not be retired.'),
  });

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
      <form onSubmit={submit}>
        <select
          data-testid="grade-retire-select"
          value={grade}
          onChange={(e) => {
            setGrade(e.target.value);
            setError('');
          }}
        >
          {GRADES.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>{' '}
        <button type="submit" data-testid="grade-retire" disabled={retire.isPending}>
          Retire grade
        </button>
        {error && (
          <span role="alert" data-testid="grade-error">
            {error}
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 7.25, Component: Grades });
