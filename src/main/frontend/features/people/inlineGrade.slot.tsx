import { useEffect, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { postJson } from '../../api/http';
import { useRowAction } from '../../query/rowAction';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { useSheetToday } from '../sheet/sheet';
import { useGrades, gradeOn } from './people';
import type { Person } from './people';

// Inline grade: a grade select and a save button on each person's row. Saving records the chosen
// grade from the sheet's today exactly as the person form would (with the version the row loaded),
// keeping the person's name, terms, contact and tags.

function InlineGradeHead() {
  return <th>Set grade</th>;
}

function PersonInlineGrade({ person }: { person: Person }) {
  const grades = useGrades();
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const today = useSheetToday();
  const queryClient = useQueryClient();
  const current = gradeOn(person, today) ?? person.grade;
  const [grade, setGrade] = useState(current);
  useEffect(() => setGrade(current), [current]);
  const save = useMutation({
    mutationFn: (v: { grade: string; version: number }) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${person.id}/grade`, {
        grade: v.grade,
        version: v.version,
        by: user,
      }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const run = useRowAction(`person-${person.id}`, save);

  return (
    <td>
      <select
        data-testid="person-inline-grade"
        value={grade}
        onChange={(e) => {
          setGrade(e.target.value);
          save.reset();
        }}
      >
        {grades.map((g) => (
          <option key={g} value={g}>
            {g}
          </option>
        ))}
      </select>
      <button
        type="button"
        data-testid="person-inline-grade-save"
        disabled={save.isPending}
        onClick={() => run({ grade, version: person.version })}
      >
        Save grade
      </button>
      {save.isError && <span data-testid="person-error">The grade could not be saved.</span>}
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 3, Component: InlineGradeHead }),
  PersonColumns.fill({ order: 3, Component: PersonInlineGrade }),
];
