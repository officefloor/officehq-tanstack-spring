import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { useAddGrade, useGradeCodes, useGrades, useMergeGrade, useRetireGrade } from './useGrades';

/** The sheet's grades, each shown as retired or not, and the select and button that retire one.
 *  A retired grade cannot be chosen for a new person or in an edit; people on it keep it. */
function Grades({ sheetId }: { sheetId: string }) {
  const grades = useGrades(sheetId).data ?? [];
  const retire = useRetireGrade(sheetId);
  const submitOnce = useSubmitOnce(retire);
  const codes = useGradeCodes(sheetId);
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
      <GradeAdd sheetId={sheetId} />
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

/** The entry and button that add a grade: a code of one to three capital letters (surrounding
 *  spaces ignored) not yet a grade of the sheet. A refusal shows the error, which the next change
 *  of the entry or press clears. */
function GradeAdd({ sheetId }: { sheetId: string }) {
  const add = useAddGrade(sheetId);
  const addOnce = useSubmitOnce(add);
  const [code, setCode] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    addOnce(code);
  };

  return (
    <form data-testid="grade-add-form" onSubmit={submit}>
      <label>
        New grade{' '}
        <input
          data-testid="grade-add-code"
          value={code}
          placeholder="e.g. D"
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
        <p role="alert" data-testid="grade-error">
          That grade cannot be added: a grade is one to three capital letters, not yet a grade of the sheet.
        </p>
      )}
    </form>
  );
}

/** The two selects and the button with which a steward merges a grade into another; shows the
 *  last merge done (cleared while the next runs), or the error, which the next press or a change
 *  of either select clears. */
function GradeMerge({ sheetId }: { sheetId: string }) {
  const codes = useGradeCodes(sheetId);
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
      {codes.map((g) => (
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
