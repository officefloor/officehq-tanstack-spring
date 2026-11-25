import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { useSubmitOnce } from '../../api/once';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';
import { addGrade, gradesKey, mergeGrade, retireGrade, useGrades, useSheetGrades } from './grades';

// The grades: each with whether it is retired, then an entry and button to add one (a code of one
// to three capital letters not yet a grade; anything else is refused, with the error beside the
// button), and a select and button to retire one. A grade
// already retired is refused, with the error beside the button. Below, two selects and a button
// for a steward to merge one grade into another (shown once done; refused for anyone else, or
// the same grade twice).
function Grades({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const sheetGrades = useSheetGrades(sheetId);
  const grades = useGrades(sheetId).data ?? sheetGrades.map((grade) => ({ grade, retired: false }));
  const [grade, setGrade] = useState('A');
  const submitOnce = useSubmitOnce();

  const [code, setCode] = useState('');
  const submitAddOnce = useSubmitOnce();
  const add = useMutation({
    mutationFn: (g: string) => addGrade(sheetId, g, user),
    onSuccess: async () => {
      setCode('');
      await queryClient.invalidateQueries({ queryKey: gradesKey(sheetId) });
    },
  });

  const retire = useMutation({
    mutationFn: (g: string) => retireGrade(sheetId, g, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: gradesKey(sheetId) });
    },
  });

  const [mergeFrom, setMergeFrom] = useState('A');
  const [mergeInto, setMergeInto] = useState('B');
  const submitMergeOnce = useSubmitOnce();
  const merge = useMutation({
    mutationFn: (v: { from: string; into: string }) => mergeGrade(sheetId, v.from, v.into, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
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
        data-testid="grade-add-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitAddOnce(() => {
            add.reset();
            return add.mutateAsync(code);
          });
        }}
      >
        <label>
          New grade{' '}
          <input
            data-testid="grade-add-code"
            value={code}
            maxLength={100}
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
          <span data-testid="grade-error" role="alert">
            A grade is one to three capital letters, not already a grade.
          </span>
        )}
      </form>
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
            {sheetGrades.map((g) => (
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
      <form
        data-testid="grade-merge-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitMergeOnce(() => {
            merge.reset();
            return merge.mutateAsync({ from: mergeFrom, into: mergeInto });
          });
        }}
      >
        <label>
          Merge{' '}
          <select
            data-testid="grade-merge-from"
            value={mergeFrom}
            onChange={(e) => {
              setMergeFrom(e.target.value);
              merge.reset();
            }}
          >
            {sheetGrades.map((g) => (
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
            value={mergeInto}
            onChange={(e) => {
              setMergeInto(e.target.value);
              merge.reset();
            }}
          >
            {sheetGrades.map((g) => (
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
          <span data-testid="grade-error" role="alert">
            The grade could not be merged.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 8, Component: Grades });
