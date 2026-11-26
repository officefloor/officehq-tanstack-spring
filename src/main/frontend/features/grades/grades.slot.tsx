import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { GRADES } from '../people/usePeople';
import type { Grade } from '../people/usePeople';

/** One of the sheet's grades, and whether it is retired. */
export type GradeEntry = { grade: Grade; retired: boolean };

export const gradesKey = (sheetId: string) => ['sheet', sheetId, 'grades'] as const;

/**
 * The sheet's grades (one row each, showing whether it is retired) and the select and button that
 * retire one. A retired grade cannot be chosen for a new person or in an edit; people already on it
 * keep it. Retiring a grade already retired is refused with the error beside the button, which goes
 * as soon as the select is changed or the button pressed again.
 */
function Grades({ sheetId, user }: { sheetId: string; user: string }) {
  const list = useQuery({
    queryKey: gradesKey(sheetId),
    queryFn: () => getJson<GradeEntry[]>(`/api/sheets/${encodeURIComponent(sheetId)}/grades`),
  });
  const [grade, setGrade] = useState<Grade>('A');
  const queryClient = useQueryClient();
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: { grade: Grade; user: string }) =>
      postJson<GradeEntry>(`/api/sheets/${encodeURIComponent(sheetId)}/grades/retire`, body),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: gradesKey(sheetId) });
    },
  });

  return (
    <section>
      <h2>Grades</h2>
      <ul>
        {(list.data ?? []).map((g) => (
          <li key={g.grade} data-testid={`grade-row-${g.grade}`}>
            {g.grade} — retired: <span data-testid="grade-retired">{g.retired ? 'yes' : 'no'}</span>
          </li>
        ))}
      </ul>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          submit({ grade, user });
        }}
      >
        <select
          data-testid="grade-retire-select"
          value={grade}
          onChange={(e) => {
            setGrade(e.target.value as Grade);
            save.reset();
          }}
        >
          {GRADES.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>{' '}
        <button type="submit" data-testid="grade-retire" disabled={save.isPending}>
          Retire grade
        </button>
        {save.isError && (
          <span role="alert" data-testid="grade-error">
            {' '}
            The grade could not be retired.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 8, Component: Grades });
