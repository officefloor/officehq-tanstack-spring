import { useGradeCodes } from '../grades/grades';
import { useState } from 'react';
import { PersonRow } from '../../slots/defs/personRow';
import { useRowAction } from './rowAction';
import { GRADES, useInlineGrade, usePeople } from './people';

/** A grade select and save button on the person's row: saves the chosen grade from the sheet's
 *  today, as the person form would. */
function PersonInlineGrade({ sheet, personId }: { sheet: string; personId: number }) {
  const grades = useGradeCodes(sheet);
  const people = usePeople(sheet);
  const person = people.data?.find((p) => p.id === personId);
  const save = useInlineGrade(sheet, personId);
  const [chosen, setChosen] = useState<string>();
  const acted = useRowAction(personId, () => save.reset());
  const grade = chosen ?? person?.grade ?? GRADES[0];
  return (
    <td>
      <select
        data-testid="person-inline-grade"
        value={grade}
        onChange={(e) => {
          setChosen(e.target.value);
          save.reset();
        }}
      >
        {grades.map((g) => <option key={g} value={g}>{g}</option>)}
      </select>{' '}
      <button
        type="button"
        data-testid="person-inline-grade-save"
        disabled={save.isPending}
        onClick={() => {
          acted();
          save.mutate(grade, { onSuccess: () => setChosen(undefined) });
        }}
      >
        Save grade
      </button>
      {save.isError && <p data-testid="person-error">Could not save the grade.</p>}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 13, Component: PersonInlineGrade });
