import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { type Grade, type PersonView } from './usePeople';
import { usePersonSelection } from './usePersonSelection';
import { useGradeCodes } from '../grades/useGrades';

type BulkGradeResult = { changed: number; refused: number };

function SelectHead() {
  return <th>Select</th>;
}

// The checkbox that ticks the person for a bulk grade.
function PersonSelect({ sheetId, person }: { sheetId: string; user: string; person: PersonView }) {
  const selection = usePersonSelection(sheetId);
  return (
    <td>
      <input
        type="checkbox"
        data-testid="person-select"
        aria-label="Select person"
        checked={selection.selected.has(person.id)}
        onChange={(e) => selection.toggle(person.id, e.target.checked)}
      />
    </td>
  );
}

// Give the ticked people a grade from a date (blank: the sheet's today, decided by the server). Each
// is given it in list order exactly as the person form would; shows how many were changed. The
// count goes while it runs.
function BulkGrade({ sheetId, user }: { sheetId: string; user: string }) {
  const gradeCodes = useGradeCodes(sheetId);
  const queryClient = useQueryClient();
  const { selected, clear } = usePersonSelection(sheetId);
  const [grade, setGrade] = useState<Grade>('A');
  const [from, setFrom] = useState('');
  const apply = useSingleFlightMutation({
    mutationFn: (v: { ids: number[]; grade: Grade; from: string }) =>
      postJson<BulkGradeResult>(`/api/sheets/${encodeURIComponent(sheetId)}/people/bulk-grade`, {
        ids: v.ids,
        grade: v.grade,
        from: v.from || null,
        user,
      }),
    onSuccess: () => {
      clear();
      setFrom('');
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] }),
  });

  return (
    <section data-testid="bulk-grade-section">
      <h2>Grade selected people</h2>
      <p>
        {selected.size} selected{' '}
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
            {gradeCodes.map((g) => (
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
          onClick={() => {
            apply.reset();
            apply.mutate({ ids: [...selected], grade, from: from.trim() });
          }}
        >
          Grade selected
        </button>
      </p>
      {apply.isSuccess && (
        <p>
          Changed <span data-testid="bulk-graded">{apply.data.changed}</span>.
        </p>
      )}
      {apply.isError && (
        <p role="alert" data-testid="person-error">
          The selected people could not be given the grade.
        </p>
      )}
    </section>
  );
}

export const contributions = [
  PersonHead.fill({ order: 1, Component: SelectHead }),
  PersonCells.fill({ order: 1, Component: PersonSelect }),
  SheetBody.fill({ order: 11.5, Component: BulkGrade }),
];
