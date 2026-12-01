import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { GRADES } from '../people/people';
import { useGrades, useRetireGrade } from './grades';

/** The sheet's grades, each shown retired or not, and the select and button to retire one. A retired
 *  grade stays with the people on it, but cannot be chosen for anyone. */
function Grades({ sheet }: { sheet: string }) {
  const grades = useGrades(sheet);
  const retire = useRetireGrade(sheet);
  const [grade, setGrade] = useState<string>(GRADES[0]);
  return (
    <section data-testid="grades">
      <h2>Grades</h2>
      <form
        data-testid="grade-retire-form"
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
        {retire.isError && <p data-testid="grade-error">Could not retire the grade: is it already retired?</p>}
      </form>
      {grades.isError && <p data-testid="grades-error">Could not load the grades.</p>}
      <table data-testid="grades-list">
        <tbody>
          {(grades.data ?? []).map((g) => (
            <tr key={g.grade} data-testid={`grade-row-${g.grade}`}>
              <td>{g.grade}</td>
              <td>
                Retired <span data-testid="grade-retired">{g.retired ? 'yes' : 'no'}</span>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 5.02, Component: Grades });
