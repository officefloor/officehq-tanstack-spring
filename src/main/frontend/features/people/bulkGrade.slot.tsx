import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useGrades } from './usePeople';
import type { Grade, Person } from './usePeople';
import { clearPersonSelection, setPersonSelected, usePersonSelection } from './usePersonSelection';

type Result = { changed: number };

/** The tick that selects a person for the actions on several people at once. */
function PersonSelect({ sheetId, person }: { sheetId: string; person: Person }) {
  const selection = usePersonSelection(sheetId);
  return (
    <td>
      <input
        type="checkbox"
        data-testid="person-select"
        aria-label={`Select ${person.name}`}
        checked={selection.has(person.id)}
        onChange={(e) => setPersonSelected(sheetId, person.id, e.target.checked)}
      />
    </td>
  );
}

/**
 * Gives every ticked person a grade from a date (blank: the sheet's today), each in list order and
 * exactly as the person form would. Shows how many were changed; the count goes while the next
 * press runs. A refused press changes nothing and shows the error until the form is changed or
 * pressed again.
 */
function BulkGrade({ sheetId, user }: { sheetId: string; user: string }) {
  const selection = usePersonSelection(sheetId);
  const [grade, setGrade] = useState<Grade>('A');
  const grades = useGrades(sheetId);
  const [from, setFrom] = useState('');
  const queryClient = useQueryClient();
  const [apply, submit] = useSubmitOnce({
    mutationFn: (body: { ids: number[]; grade: Grade; from: string | null; user: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/people/grade`, body),
    onSuccess: async () => {
      clearPersonSelection(sheetId);
      setFrom('');
      // A grade changes what is due on the person's claims: re-read everything on the sheet.
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });

  return (
    <p>
      <label>
        Grade{' '}
        <select
          data-testid="bulk-grade"
          value={grade}
          onChange={(e) => {
            setGrade(e.target.value as Grade);
            apply.reset();
          }}
        >
          {grades.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>
      </label>{' '}
      <label>
        From{' '}
        <input
          type="date"
          data-testid="bulk-grade-from"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            apply.reset();
          }}
        />
      </label>{' '}
      <button
        type="button"
        data-testid="bulk-grade-apply"
        disabled={apply.isPending}
        onClick={() => submit({ ids: [...selection], grade, from: from.trim() || null, user })}
      >
        Grade selected people
      </button>
      {apply.isSuccess && (
        <>
          {' '}Changed: <strong data-testid="bulk-graded">{apply.data.changed}</strong>
        </>
      )}
      {apply.isError && <span role="alert" data-testid="person-error"> The people could not be given the grade.</span>}
    </p>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 1, Component: () => <th>Select</th> }),
  PersonCells.fill({ order: 1, Component: PersonSelect }),
  SheetBody.fill({ order: 11, Component: BulkGrade }),
];
