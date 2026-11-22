import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { GRADES } from '../people/people';
import { gradesKey, gradesPath, useGrades } from './grades';
import type { GradeState } from './grades';

/**
 * The sheet's grades and a form to retire one. A retired grade may no longer be chosen for a person
 * (by the person form, the quick-add bar or an import); people already on it keep it.
 */
function Grades({ user, sheet }: { user: string; sheet: string }) {
  const grades = useGrades(sheet);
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

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    if ((grades.data ?? []).some((g) => g.grade === grade && g.retired)) {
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
        {(grades.data ?? []).map((g) => (
          <li key={g.grade} data-testid={`grade-row-${g.grade}`}>
            {g.grade} — retired: <span data-testid="grade-retired">{g.retired ? 'yes' : 'no'}</span>
          </li>
        ))}
      </ul>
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
          <p role="alert" data-testid="grade-error">
            {error}
          </p>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 5.5, Component: Grades });
