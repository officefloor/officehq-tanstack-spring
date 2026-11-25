import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { useSubmitOnce } from '../../api/once';
import { useCurrentUser } from '../session/session';
import { gradesKey, retireGrade, useGrades } from './grades';

const GRADES = ['A', 'B', 'C'];

// The grades: each with whether it is retired, and a select and button to retire one. A grade
// already retired is refused, with the error beside the button.
function Grades({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const grades = useGrades(sheetId).data ?? GRADES.map((grade) => ({ grade, retired: false }));
  const [grade, setGrade] = useState('A');
  const submitOnce = useSubmitOnce();

  const retire = useMutation({
    mutationFn: (g: string) => retireGrade(sheetId, g, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: gradesKey(sheetId) });
    },
  });

  return (
    <section data-testid="grades">
      <h2>Grades</h2>
      <table>
        <tbody>
          {grades.map((g) => (
            <tr key={g.grade} data-testid={`grade-row-${g.grade}`}>
              <td data-testid="grade-code">{g.grade}</td>
              <td>
                Retired: <span data-testid="grade-retired">{g.retired ? 'yes' : 'no'}</span>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <form
        data-testid="grade-retire-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            retire.reset();
            return retire.mutateAsync(grade);
          });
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
          <span data-testid="grade-error" role="alert">
            That grade is already retired.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 8, Component: Grades });
