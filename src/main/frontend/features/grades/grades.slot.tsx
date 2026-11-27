import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { GRADES } from '../people/usePeople';
import { gradesKey, useGradeCodes, useGrades, type GradeStatusView } from './useGrades';

// The sheet's grades, each showing whether it is retired, an entry and button that add one (a code of
// one to three capital letters not yet a grade; anything else is refused), and a select and button that retire one.
// People on a retired grade keep it, but it can no longer be chosen for a person. A grade already
// retired is refused, shown beside the button.
function Grades({ sheetId, user }: { sheetId: string; user: string }) {
  const grades = useGrades(sheetId);
  const gradeCodes = useGradeCodes(sheetId);
  const [code, setCode] = useState('');
  const [grade, setGrade] = useState<string>(GRADES[0]);
  const [mergeFrom, setMergeFrom] = useState<string>(GRADES[0]);
  const [mergeInto, setMergeInto] = useState<string>(GRADES[1]);
  // The last merge done, numbered so two merges with the same result are told apart.
  const [merged, setMerged] = useState<string>('');
  const [merges, setMerges] = useState(0);
  const queryClient = useQueryClient();

  const add = useSingleFlightMutation({
    mutationFn: (c: string) =>
      postJson<GradeStatusView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/grades`, { grade: c, user }),
    onSuccess: (list) => {
      queryClient.setQueryData(gradesKey(sheetId), list);
      setCode('');
    },
  });

  const retire = useSingleFlightMutation({
    mutationFn: (g: string) => {
      if ((grades.data ?? []).some((v) => v.grade === g && v.retired)) return Promise.reject(new Error('already retired'));
      return postJson<GradeStatusView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/grades/retire`, { grade: g, user });
    },
    onSuccess: (list) => {
      queryClient.setQueryData(gradesKey(sheetId), list);
    },
  });

  const merge = useSingleFlightMutation({
    mutationFn: (v: { from: string; into: string }) =>
      postJson<{ from: string; into: string; people: number }>(
        `/api/sheets/${encodeURIComponent(sheetId)}/grades/merge`,
        { from: v.from, into: v.into, user },
      ),
    onSuccess: async (r) => {
      // Every person's grade and figures may have moved: re-read the whole sheet.
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
      const n = merges + 1;
      setMerges(n);
      setMerged(`#${n}: ${r.from} into ${r.into} (${r.people} ${r.people === 1 ? 'person' : 'people'})`);
    },
  });

  const clearErrors = () => {
    add.reset();
    retire.reset();
    merge.reset();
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
      <form
        onSubmit={(e) => {
          e.preventDefault();
          clearErrors();
          add.mutate(code);
        }}
      >
        <label>
          New grade{' '}
          <input
            data-testid="grade-add-code"
            value={code}
            placeholder="one to three capital letters"
            onChange={(e) => {
              setCode(e.target.value);
              clearErrors();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="grade-add" disabled={add.isPending}>
          Add grade
        </button>
      </form>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          clearErrors();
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
              clearErrors();
            }}
          >
            {gradeCodes.map((g) => (
              <option key={g} value={g}>
                {g}
              </option>
            ))}
          </select>
        </label>{' '}
        <button type="submit" data-testid="grade-retire" disabled={retire.isPending}>
          Retire grade
        </button>
        {(add.isError || retire.isError || merge.isError) && (
          <span role="alert" data-testid="grade-error">
            {' '}
            {add.isError
              ? 'That grade is refused: a new grade is one to three capital letters, not yet a grade.'
              : retire.isError
                ? 'That grade is already retired.'
                : 'That merge is refused: a steward merges two different grades.'}
          </span>
        )}
      </form>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          clearErrors();
          setMerged('');
          merge.mutate({ from: mergeFrom, into: mergeInto });
        }}
      >
        <label>
          Merge{' '}
          <select
            data-testid="grade-merge-from"
            value={mergeFrom}
            onChange={(e) => {
              setMergeFrom(e.target.value);
              clearErrors();
            }}
          >
            {gradeCodes.map((g) => (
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
              clearErrors();
            }}
          >
            {gradeCodes.map((g) => (
              <option key={g} value={g}>
                {g}
              </option>
            ))}
          </select>
        </label>{' '}
        <button type="submit" data-testid="grade-merge" disabled={merge.isPending}>
          Merge grade
        </button>{' '}
        <span data-testid="grade-merged">{merged}</span>
      </form>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 7.62, Component: Grades });
