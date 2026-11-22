import { useEffect, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { peoplePath } from './people';
import { useSheetGrades } from '../grades/grades';
import type { Grade, Person } from './people';
import { usePersonError } from './personError';
import { sheetKey } from '../session/session';

/**
 * The person's grade set from their row: a select of the grades and a save that records the chosen
 * grade from the sheet's today, exactly as the person form would.
 */
function InlineGradeCell({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const grades = useSheetGrades(sheet);
  const queryClient = useQueryClient();
  const [grade, setGrade] = useState<Grade>(person.grade);
  const [error, setError] = usePersonError(sheet, person.id);
  const once = useSubmitOnce();

  // the select follows the grade the row shows whenever that changes
  useEffect(() => setGrade(person.grade), [person.grade]);

  const save = useMutation({
    onSettled: once.release,
    mutationFn: (g: Grade) => postJson<Person>(`${peoplePath(sheet)}/${person.id}/grade`, { user, grade: g }),
    // a grade moves dues, totals and summaries across the sheet
    onSuccess: () => queryClient.invalidateQueries({ queryKey: sheetKey(sheet) }),
    onError: () => setError('This person could not be given that grade.'),
  });

  const press = () => {
    setError('');
    if (!once.take()) return;
    save.mutate(grade);
  };

  return (
    <td>
      <select
        data-testid="person-inline-grade"
        value={grade}
        onChange={(e) => {
          setGrade(e.target.value as Grade);
          setError('');
        }}
      >
        {grades.map((g) => (
          <option key={g} value={g}>
            {g}
          </option>
        ))}
      </select>{' '}
      <button type="button" data-testid="person-inline-grade-save" disabled={save.isPending} onClick={press}>
        Save grade
      </button>
      {error && (
        <p role="alert" data-testid="person-error">
          {error}
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 3, Component: () => <th>Set grade</th> }),
  PersonCells.fill({ order: 3, Component: InlineGradeCell }),
];
