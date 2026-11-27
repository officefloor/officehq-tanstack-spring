import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { GRADES } from '../people/usePeople';
import { gradesKey, useGrades, type GradeStatusView } from './useGrades';

// The sheet's grades, each showing whether it is retired, and a select and button that retire one.
// People on a retired grade keep it, but it can no longer be chosen for a person. A grade already
// retired is refused, shown beside the button.
function Grades({ sheetId, user }: { sheetId: string; user: string }) {
  const grades = useGrades(sheetId);
  const [grade, setGrade] = useState<string>(GRADES[0]);
  const queryClient = useQueryClient();

  const retire = useSingleFlightMutation({
    mutationFn: (g: string) => {
      if ((grades.data ?? []).some((v) => v.grade === g && v.retired)) return Promise.reject(new Error('already retired'));
      return postJson<GradeStatusView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/grades/retire`, { grade: g, user });
    },
    onSuccess: (list) => {
      queryClient.setQueryData(gradesKey(sheetId), list);
    },
  });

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
      <form
        onSubmit={(e) => {
          e.preventDefault();
          retire.reset();
          retire.mutate(grade);
        }}
      >
        <label>
          Grade{' '}
          <select
            data-testid="grade-retire-select"
            value={grade}
            onChange={(e) => {
              setGrade(e.target.value);
              retire.reset();
            }}
          >
            {GRADES.map((g) => (
              <option key={g} value={g}>
                {g}
              </option>
            ))}
          </select>
        </label>{' '}
        <button type="submit" data-testid="grade-retire" disabled={retire.isPending}>
          Retire grade
        </button>
        {retire.isError && (
          <span role="alert" data-testid="grade-error">
            {' '}That grade is already retired.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 7.62, Component: Grades });
