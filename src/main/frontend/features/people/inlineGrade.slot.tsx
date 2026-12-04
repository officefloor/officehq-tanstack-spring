import { useState } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { useInlineGrade, usePeople, type Grade } from './usePeople';
import { usePersonRowAction } from './usePersonRowAction';
import { useGradeCodes } from '../grades/useGrades';

function InlineGradeHead() {
  return <th>Set grade</th>;
}

/**
 * The person's grade select and its save button: records the chosen grade from the sheet's today
 * exactly as the person form would. A refused save shows the person's error, which the next action
 * on the row or a change of the select clears.
 */
function PersonInlineGrade({ sheetId, personId }: { sheetId: string; personId: number }) {
  const person = (usePeople(sheetId).data ?? []).find((p) => p.id === personId);
  const save = useInlineGrade(sheetId, personId);
  const saveOnce = useSubmitOnce(save);
  const touchRow = usePersonRowAction(sheetId, personId, () => save.reset());
  // the grade chosen in the select; null: the person's grade as shown
  const [chosen, setChosen] = useState<Grade | null>(null);
  const grade = chosen ?? person?.grade ?? 'A';
  const GRADES = useGradeCodes(sheetId);
  return (
    <td>
      <select
        data-testid="person-inline-grade"
        value={grade}
        onChange={(e) => {
          setChosen(e.target.value as Grade);
          save.reset();
        }}
      >
        {GRADES.map((g) => (
          <option key={g} value={g}>
            {g}
          </option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="person-inline-grade-save"
        disabled={save.isPending || !person}
        onClick={() => {
          if (!person) return;
          touchRow();
          saveOnce({ grade, version: person.version }, { onSuccess: () => setChosen(null) });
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
  PersonHead.fill({ order: 3, Component: InlineGradeHead }),
  PersonRow.fill({ order: 3, Component: PersonInlineGrade }),
];
