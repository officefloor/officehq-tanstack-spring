import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { BASE_GRADES, useAddGrade, useGradeCodes, useGrades, useMergeGrade, useRetireGrade } from './grades';

/** The sheet's grades, each shown retired or not; the entry and button to add one (a code of one to
 *  three capital letters not yet a grade); and the select and button to retire one. A retired grade
 *  stays with the people on it, but cannot be chosen for anyone. */
function Grades({ sheet }: { sheet: string }) {
  const grades = useGrades(sheet);
  const codes = useGradeCodes(sheet);
  const add = useAddGrade(sheet);
  const [code, setCode] = useState('');
  const retire = useRetireGrade(sheet);
  const [grade, setGrade] = useState<string>(BASE_GRADES[0]);
  const merge = useMergeGrade(sheet);
  const [from, setFrom] = useState<string>(BASE_GRADES[0]);
  const [into, setInto] = useState<string>(BASE_GRADES[1]);
  return (
    <section data-testid="grades">
      <h2>Grades</h2>
      <form
        data-testid="grade-add-form"
        onSubmit={(e) => {
          e.preventDefault();
          add.reset();
          retire.reset();
          merge.reset();
          add.mutate(code, { onSuccess: () => setCode('') });
        }}
      >
        <label>
          New grade{' '}
          <input
            data-testid="grade-add-code"
            placeholder="A to ZZZ"
            size={5}
            value={code}
            onChange={(e) => {
              setCode(e.target.value);
              add.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="grade-add" disabled={add.isPending}>
          Add grade
        </button>
        {add.isError && (
          <p data-testid="grade-error">Could not add the grade: give one to three capital letters not yet a grade.</p>
        )}
      </form>
      <form
        data-testid="grade-retire-form"
        onSubmit={(e) => {
          e.preventDefault();
          add.reset();
          retire.reset();
          merge.reset();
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
            {codes.map((g) => (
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
      <form
        data-testid="grade-merge-form"
        onSubmit={(e) => {
          e.preventDefault();
          add.reset();
          merge.reset();
          retire.reset();
          merge.mutate({ from, into });
        }}
      >
        <label>
          Merge{' '}
          <select
            data-testid="grade-merge-from"
            value={from}
            onChange={(e) => {
              setFrom(e.target.value);
              merge.reset();
            }}
          >
            {codes.map((g) => (
              <option key={g} value={g}>
                {g}
              </option>
            ))}
          </select>
        </label>{' '}
        <label>
          into{' '}
          <select
            data-testid="grade-merge-into"
            value={into}
            onChange={(e) => {
              setInto(e.target.value);
              merge.reset();
            }}
          >
            {codes.map((g) => (
              <option key={g} value={g}>
                {g}
              </option>
            ))}
          </select>
        </label>{' '}
        <button type="submit" data-testid="grade-merge" disabled={merge.isPending}>
          Merge grade
        </button>{' '}
        <span data-testid="grade-merged">
          {merge.isSuccess ? `${merge.data.from} into ${merge.data.into}: ${merge.data.moved} moved` : ''}
        </span>
        {merge.isError && (
          <p data-testid="grade-error">Could not merge the grades: only a steward may, and not a grade into itself.</p>
        )}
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
