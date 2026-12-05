import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet, sheetKey } from '../sheet/sheetQuery';
import type { Person } from './peopleQuery';
import { GRADES, bulkGrade } from './peopleQuery';
import { clearRowError } from './rowError';
import { clearSelectedPeople, selectPerson, useSelectedPeople } from './personSelection';
import { useSheetGrades } from '../grades/gradesQuery';

// The checkbox that ticks a person for a bulk grade.
function SelectCell({ person }: { person: Person }) {
  const selected = useSelectedPeople();
  return (
    <td>
      <input
        type="checkbox"
        data-testid="person-select"
        aria-label="Select person"
        checked={selected.has(person.id)}
        onChange={(e) => selectPerson(person.id, e.target.checked)}
      />
    </td>
  );
}

// "Grade selected": gives every ticked person a grade from a date (blank for the sheet's today), in
// list order, exactly as the person form would, and shows how many were changed. The count is
// cleared while a new press runs.
function BulkGrade() {
  const grades = useSheetGrades();
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const queryClient = useQueryClient();
  const selected = useSelectedPeople();
  const [grade, setGrade] = useState<string>('A');
  const [from, setFrom] = useState('');
  const [graded, setGraded] = useState<number | null>(null);
  const [error, setError] = useState('');
  // A selection belongs to the sheet it was made on.
  useEffect(() => {
    clearSelectedPeople();
    setGraded(null);
    setError('');
  }, [sheetId]);

  const run = useSingleMutation({
    mutationFn: (input: { ids: number[]; grade: string; from: string }) =>
      bulkGrade(sheetId, input.ids, input.grade, input.from, user),
    onSuccess: async (r) => {
      // A grade changes dues and every total: re-read the sheet's data.
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
      clearSelectedPeople();
      setGraded(r.graded);
    },
    onError: () => setError('The selected people could not be given the grade.'),
  });

  if (!user || !sheet.data) return null;

  return (
    <section data-testid="bulk-grade-panel">
      <label>
        Grade{' '}
        <select
          data-testid="bulk-grade"
          value={grade}
          onChange={(e) => {
            setGrade(e.target.value);
            setError('');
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
            setError('');
          }}
        />
      </label>{' '}
      <button
        type="button"
        data-testid="bulk-grade-apply"
        disabled={run.isPending}
        onClick={() => {
          setGraded(null);
          setError('');
          selected.forEach((id) => clearRowError(id));
          run.mutate({ ids: [...selected], grade, from: from.trim() });
        }}
      >
        Grade selected ({selected.size})
      </button>{' '}
      {graded !== null && (
        <>
          Changed <span data-testid="bulk-graded">{graded}</span>
        </>
      )}
      {error && (
        <span data-testid="person-error" role="alert">
          {error}
        </span>
      )}
    </section>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 1, Component: () => <th>Select</th> }),
  PersonColumnCells.fill({ order: 1, Component: SelectCell }),
  HomeMain.fill({ order: 11, Component: BulkGrade }),
];
