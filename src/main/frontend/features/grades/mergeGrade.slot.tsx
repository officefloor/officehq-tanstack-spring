import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { sheetKey } from '../sheet/sheetQuery';
import { GRADES } from '../people/peopleQuery';
import { mergeGrade } from './gradesQuery';
import { useSheetGrades } from './gradesQuery';

// "Merge grade" (a steward): everyone whose grade in force today is the merged grade is given the
// other from the sheet's today, and retroactively every grade record of theirs on the merged grade
// becomes the other (so all their claims use its rates); the panel shows how many were moved. The same grade twice, or anyone
// but a steward, is refused (the grade error) and changes nothing. The count is cleared while a new
// press runs, and when the sheet changes.
function MergeGrade() {
  const grades = useSheetGrades();
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const queryClient = useQueryClient();
  const [from, setFrom] = useState<string>(GRADES[0]);
  const [into, setInto] = useState<string>(GRADES[1]);
  const [merged, setMerged] = useState<number | null>(null);
  const [error, setError] = useState('');
  useEffect(() => {
    setMerged(null);
    setError('');
  }, [sheetId]);

  const run = useSingleMutation({
    mutationFn: (input: { from: string; into: string }) => mergeGrade(sheetId, input.from, input.into, user),
    onSuccess: async (r) => {
      // A grade changes dues and every total: re-read the sheet's data.
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
      setMerged(r.merged);
    },
    onError: () => setError('The grade could not be merged.'),
  });

  if (!user || !sheetId) return null;

  const select = (testId: string, label: string, value: string, set: (v: string) => void) => (
    <select
      data-testid={testId}
      aria-label={label}
      value={value}
      onChange={(e) => {
        set(e.target.value);
        setError('');
      }}
    >
      {grades.map((g) => (
        <option key={g} value={g}>
          {g}
        </option>
      ))}
    </select>
  );

  return (
    <section data-testid="grade-merge-panel">
      Merge grade {select('grade-merge-from', 'Grade to merge', from, setFrom)} into{' '}
      {select('grade-merge-into', 'Grade to merge into', into, setInto)}{' '}
      <button
        type="button"
        data-testid="grade-merge"
        disabled={run.isPending}
        onClick={() => {
          setMerged(null);
          setError('');
          run.mutate({ from, into });
        }}
      >
        Merge
      </button>{' '}
      {merged !== null && (
        <>
          Changed <span data-testid="grade-merged">{merged}</span>
        </>
      )}
      {error && (
        <span data-testid="grade-error" role="alert">
          {error}
        </span>
      )}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 11.65, Component: MergeGrade });
