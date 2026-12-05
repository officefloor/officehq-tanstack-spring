import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError } from '../../api/http';
import { useSingleMutation } from '../../query/useSingleMutation';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { sheetKey } from '../sheet/sheetQuery';
import { GRADES, gradePerson } from './peopleQuery';
import type { Person } from './peopleQuery';
import { useRowError } from './rowError';
import { useSheetGrades } from '../grades/gradesQuery';

// The "Set grade" column of the people table: a grade select and a save that gives the person that
// grade from the sheet's today, exactly as saving the person form would. Refused (the row's error)
// for a viewer, or when someone saved the person since the row was loaded.
function InlineGradeCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const grades = useSheetGrades();
  const queryClient = useQueryClient();
  const [grade, setGrade] = useState(person.grade);
  const [error, setError] = useRowError(person.id);
  // The row re-read from the store shows the person's current grade.
  useEffect(() => setGrade(person.grade), [person.grade, person.version]);

  const save = useSingleMutation({
    mutationFn: (g: string) => gradePerson(sheetId, person.id, person.version, g, user),
    onSuccess: async () => {
      // A grade changes dues and every total: re-read the sheet's data.
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 412
          ? 'Someone else saved this person since the sheet was loaded.'
          : 'The grade could not be saved.',
      ),
  });

  return (
    <td>
      <select
        data-testid="person-inline-grade"
        aria-label="Grade"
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
      <button
        type="button"
        data-testid="person-inline-grade-save"
        disabled={save.isPending}
        onClick={() => {
          setError('');
          save.mutate(grade);
        }}
      >
        Save grade
      </button>
      {error && (
        <span data-testid="person-error" role="alert">
          {error}
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 3, Component: () => <th>Set grade</th> }),
  PersonColumnCells.fill({ order: 3, Component: InlineGradeCell }),
];
