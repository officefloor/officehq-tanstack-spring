import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { useRowAction } from './useRowAction';
import { useGrades } from './usePeople';
import type { Grade, Person } from './usePeople';

/**
 * The grade select and save button on a person's row: records the chosen grade from the sheet's
 * today exactly as the person form would (refused, like the form, when the person has been saved
 * since the row was read). A refusal shows the person's error, which goes as soon as the grade is
 * changed or the next action on the row is taken.
 */
function PersonInlineGrade({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const [grade, setGrade] = useState<Grade>(person.grade);
  const grades = useGrades(sheetId);
  const queryClient = useQueryClient();
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: { grade: Grade; version: number; user: string }) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/grade`, body),
    onSuccess: async () => {
      // A grade changes what is due on the person's claims: re-read everything on the sheet.
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
  const taken = useRowAction(person.id, save.reset);

  return (
    <td>
      <select
        data-testid="person-inline-grade"
        aria-label={`Grade for ${person.name}`}
        value={grade}
        onChange={(e) => {
          setGrade(e.target.value as Grade);
          save.reset();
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
          taken();
          submit({ grade, version: person.version, user });
        }}
      >
        Save grade
      </button>
      {save.isError && <span role="alert" data-testid="person-error"> The grade could not be saved.</span>}
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 3, Component: () => <th>Set grade</th> }),
  PersonCells.fill({ order: 3, Component: PersonInlineGrade }),
];
