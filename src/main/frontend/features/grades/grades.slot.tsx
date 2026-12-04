import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { useGrades, useMergeGrade, useRetireGrade } from './useGrades';

/** The sheet's grades, each shown as retired or not, and the select and button that retire one.
 *  A retired grade cannot be chosen for a new person or in an edit; people on it keep it. */
function Grades({ sheetId }: { sheetId: string }) {
  const grades = useGrades(sheetId).data ?? [];
  const retire = useRetireGrade(sheetId);
  const submitOnce = useSubmitOnce(retire);
  const [grade, setGrade] = useState('A');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitOnce(grade);
  };

  return (
    <section data-testid="grades">
      <h2>Grades</h2>
      <table data-testid="grade-list">
        <thead>
          <tr>
            <th>Grade</th>
            <th>Retired</th>
          </tr>
        </thead>
        <tbody>
          {grades.map((g) => (
            <tr key={g.grade} data-testid={`grade-row-${g.grade}`}>
              <td data-testid="grade-code">{g.grade}</td>
              <td data-testid="grade-retired">{g.retired ? 'yes' : 'no'}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <form data-testid="grade-retire-form" onSubmit={submit}>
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
            {['A', 'B', 'C'].map((g) => (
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
          <p role="alert" data-testid="grade-error">
            That grade cannot be retired: it is already retired.
          </p>
        )}
      </form>
      <GradeMerge sheetId={sheetId} />
    </section>
  );
}

/** The two selects and the button with which a steward merges a grade into another; shows the
 *  last merge done (cleared while the next runs), or the error, which the next press or a change
 *  of either select clears. */
function GradeMerge({ sheetId }: { sheetId: string }) {
  const merge = useMergeGrade(sheetId);
  const mergeOnce = useSubmitOnce(merge);
  const [from, setFrom] = useState('A');
  const [into, setInto] = useState('B');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    mergeOnce({ from, into });
  };

  const select = (testId: string, value: string, set: (g: string) => void) => (
    <select
      data-testid={testId}
      value={value}
      onChange={(e) => {
        set(e.target.value);
        merge.reset();
      }}
    >
      {['A', 'B', 'C'].map((g) => (
        <option key={g} value={g}>
          {g}
        </option>
      ))}
    </select>
  );

  return (
    <form data-testid="grade-merge-form" onSubmit={submit}>
      <label>Merge grade {select('grade-merge-from', from, setFrom)}</label>{' '}
      <label>into {select('grade-merge-into', into, setInto)}</label>{' '}
      <button type="submit" data-testid="grade-merge" disabled={merge.isPending}>
        Merge grade
      </button>{' '}
      Last merge:{' '}
      <strong data-testid="grade-merged">
        {merge.isSuccess ? `${merge.data.from} into ${merge.data.into} (${merge.data.changed} changed)` : ''}
      </strong>
      {merge.isError && (
        <p role="alert" data-testid="grade-error">
          Only a steward may merge grades, and a grade cannot be merged into itself or into a retired grade.
        </p>
      )}
    </form>
  );
}

export const contribution = SheetView.fill({ order: 6.55, Component: Grades });
