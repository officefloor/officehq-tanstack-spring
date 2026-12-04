import { useState } from 'react';
import { HttpError } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { SheetView } from '../../slots/defs/sheetView';
import { useBulkGrade, type Grade } from './usePeople';
import { clearPersonSelection, selectPerson, usePersonSelection } from './usePersonSelection';
import { useGradeCodes } from '../grades/useGrades';

function SelectHead() {
  return <th>Select</th>;
}

/** The person's checkbox, selecting them for a bulk action. */
function PersonSelect({ sheetId, personId }: { sheetId: string; personId: number }) {
  const selection = usePersonSelection(sheetId);
  return (
    <td>
      <input
        type="checkbox"
        data-testid="person-select"
        checked={selection.has(personId)}
        onChange={(e) => selectPerson(sheetId, personId, e.target.checked)}
      />
    </td>
  );
}

/**
 * Gives every selected person a grade from a date (blank: the sheet's today) with one button,
 * each in list order exactly as the person form would, and shows how many were changed. The
 * count is cleared as soon as the button is pressed again; a refusal shows the error, which the
 * next press or a change of the grade or date clears.
 */
function BulkGrade({ sheetId }: { sheetId: string }) {
  const selection = usePersonSelection(sheetId);
  const bulk = useBulkGrade(sheetId);
  const gradeOnce = useSubmitOnce(bulk);
  const [grade, setGrade] = useState<Grade>('A');
  const GRADES = useGradeCodes(sheetId);
  const [from, setFrom] = useState('');
  return (
    <section data-testid="bulk-grade-bar">
      <select
        data-testid="bulk-grade"
        value={grade}
        onChange={(e) => {
          setGrade(e.target.value as Grade);
          bulk.reset();
        }}
      >
        {GRADES.map((g) => (
          <option key={g} value={g}>
            {g}
          </option>
        ))}
      </select>{' '}
      <input
        data-testid="bulk-grade-from"
        placeholder="from yyyy-mm-dd"
        value={from}
        onChange={(e) => {
          setFrom(e.target.value);
          bulk.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="bulk-grade-apply"
        disabled={bulk.isPending}
        onClick={() =>
          gradeOnce(
            { personIds: [...selection], grade, from: from.trim() },
            { onSuccess: () => clearPersonSelection(sheetId) },
          )
        }
      >
        Grade selected ({selection.size})
      </button>
      {bulk.isSuccess && (
        <>
          {' '}
          Changed <strong data-testid="bulk-graded">{bulk.data.changed}</strong>
        </>
      )}
      {bulk.isError && (
        <p role="alert" data-testid="person-error">
          {bulk.error instanceof HttpError && bulk.error.status === 400
            ? 'Enter the from-date as yyyy-mm-dd, or leave it blank for today.'
            : 'The selected people could not be given the grade.'}
        </p>
      )}
    </section>
  );
}

export const contributions = [
  PersonHead.fill({ order: 1, Component: SelectHead }),
  PersonRow.fill({ order: 1, Component: PersonSelect }),
  SheetView.fill({ order: 10.5, Component: BulkGrade }),
];
