import { useEffect, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PeopleTools } from '../../slots/defs/personRow';
import { useSheetGrades } from '../grades/grades';
import type { Grade } from '../people/people';
import { clearSelectedPeople, useSelectedPeople } from '../people/selection';
import { clearPersonErrors } from '../people/personError';
import { sheetKey } from '../session/session';

type Result = { graded: number };

/** Gives the selected people a grade from a date (blank: the sheet's today), and shows how many were changed. */
function BulkGrade({ user, sheet }: { user: string; sheet: string }) {
  const grades = useSheetGrades(sheet);
  const queryClient = useQueryClient();
  const selected = useSelectedPeople();
  const [grade, setGrade] = useState<Grade>('A');
  const [from, setFrom] = useState('');
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState('');
  const once = useSubmitOnce();

  // a selection belongs to the sheet it was made on
  useEffect(() => {
    clearSelectedPeople();
    setResult(null);
    setError('');
  }, [sheet]);

  const apply = useMutation({
    onSettled: once.release,
    mutationFn: (body: { ids: number[]; grade: Grade; from: string | null }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/people/bulk-grade`, { user, ...body }),
    onSuccess: async (r) => {
      clearSelectedPeople();
      setFrom('');
      // a grade moves dues, totals and summaries across the sheet
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheet) });
      setResult(r);
    },
    onError: () => setError('The selected people could not be given that grade.'),
  });

  const press = () => {
    setResult(null);
    setError('');
    // grading the selected people is the next action on their rows: their old row errors go
    clearPersonErrors(sheet, selected);
    const d = from.trim();
    if (d !== '' && !/^\d{4}-\d{2}-\d{2}$/.test(d)) {
      setError('Type a date as YYYY-MM-DD, or leave it blank for today.');
      return;
    }
    if (!once.take()) return;
    apply.mutate({ ids: [...selected], grade, from: d === '' ? null : d });
  };

  return (
    <div>
      <label>
        Grade selected{' '}
        <select
          data-testid="bulk-grade"
          value={grade}
          onChange={(e) => {
            setGrade(e.target.value as Grade);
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
        from{' '}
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
      <button type="button" data-testid="bulk-grade-apply" disabled={apply.isPending} onClick={press}>
        Give grade
      </button>
      {result && (
        <>
          {' '}
          Changed <span data-testid="bulk-graded">{result.graded}</span>
        </>
      )}
      {error && (
        <p role="alert" data-testid="person-error">
          {error}
        </p>
      )}
    </div>
  );
}

export const contribution = PeopleTools.fill({ order: 40, Component: BulkGrade });
