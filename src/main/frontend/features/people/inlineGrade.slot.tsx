import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { usePersonRowAction } from './usePersonRowAction';
import { peopleKey, type Grade, type PersonView } from './usePeople';
import { useGradeCodes } from '../grades/useGrades';

function InlineGradeHead() {
  return <th>Set grade</th>;
}

// A grade select and a save button on the person's row: saving records the chosen grade from the
// sheet's today, exactly as the person form would with a blank from-date.
function PersonInlineGrade({ sheetId, user, person }: { sheetId: string; user: string; person: PersonView }) {
  const gradeCodes = useGradeCodes(sheetId);
  const [grade, setGrade] = useState<Grade>(person.grade);
  const queryClient = useQueryClient();

  // The select follows the grade the row shows whenever the store changes it.
  useEffect(() => setGrade(person.grade), [person.grade]);

  const save = useSingleFlightMutation({
    mutationFn: (g: Grade) =>
      postJson<PersonView>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/grade`, { grade: g, user }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });

  const announce = usePersonRowAction(person.id, () => save.reset());

  return (
    <td>
      <select
        data-testid="person-inline-grade"
        aria-label="Grade"
        value={grade}
        onChange={(e) => {
          setGrade(e.target.value as Grade);
          save.reset();
        }}
      >
        {gradeCodes.map((g) => (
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
          announce();
          save.reset();
          save.mutate(grade);
        }}
      >
        Save grade
      </button>
      {save.isError && (
        <p role="alert" data-testid="person-error">
          The grade could not be saved.
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 6, Component: InlineGradeHead }),
  PersonCells.fill({ order: 6, Component: PersonInlineGrade }),
];
