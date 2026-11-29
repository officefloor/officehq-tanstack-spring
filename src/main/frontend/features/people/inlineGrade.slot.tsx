import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { usePersonRowAction } from './rowAction';
import { useGrades, peopleKey, usePeople, type Grade, type Person } from './people';

function InlineGradeHead() {
  return <th>Set grade</th>;
}

// A grade select and save on the person's row: records the chosen grade from the sheet's today exactly as saving
// the person through the person form would. A refusal shows the row's error and changes nothing.
function InlineGrade({ sheet, personId }: { sheet: string; personId: number }) {
  const grades = useGrades(sheet);
  const qc = useQueryClient();
  const people = usePeople(sheet);
  const person = people.data?.find((p) => p.id === personId);
  // the grade chosen; unset: the grade the person has now
  const [chosen, setChosen] = useState<Grade | undefined>(undefined);
  const grade = chosen ?? person?.grade ?? 'A';
  const once = useSubmitOnce();
  const save = useMutation({
    mutationFn: (g: Grade) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${personId}/grade`, { grade: g }),
    onSuccess: async () => {
      setChosen(undefined);
      await qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const rowActionTaken = usePersonRowAction(sheet, personId, () => save.reset());

  return (
    <td>
      <select
        data-testid="person-inline-grade"
        aria-label="Grade"
        value={grade}
        onChange={(e) => {
          setChosen(e.target.value as Grade);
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
        onClick={() =>
          once(() => {
            save.reset();
            rowActionTaken();
            return save.mutateAsync(grade);
          })
        }
      >
        Save grade
      </button>
      {save.isError && (
        <span data-testid="person-error" role="alert">
          {' '}The grade could not be saved.
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 5, Component: InlineGradeHead }),
  PersonCells.fill({ order: 5, Component: InlineGrade }),
];
