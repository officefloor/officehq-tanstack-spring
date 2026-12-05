import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { GRADES } from '../people/peopleQuery';
import { addGrade, gradesKey, retireGrade, useGrades } from './gradesQuery';

// The grades panel: each grade and whether it is retired, and a select and button to retire one.
// Retiring a grade already retired is refused (the panel's error) and changes nothing.
function Grades() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const grades = useGrades(sheetId, user);
  const queryClient = useQueryClient();
  const [grade, setGrade] = useState<string>(GRADES[0]);
  const [error, setError] = useState('');
  const [code, setCode] = useState('');
  useEffect(() => setError(''), [sheetId]);

  const add = useSingleMutation({
    mutationFn: (g: string) => addGrade(sheetId, g, user),
    onSuccess: async (now) => {
      setCode('');
      queryClient.setQueryData(gradesKey(sheetId), now);
      await queryClient.invalidateQueries({ queryKey: gradesKey(sheetId) });
    },
    onError: () => setError('The grade could not be added: a grade is one to three capital letters, not yet a grade.'),
  });

  const retire = useSingleMutation({
    mutationFn: (g: string) => retireGrade(sheetId, g, user),
    onSuccess: async (now) => {
      queryClient.setQueryData(gradesKey(sheetId), now);
      await queryClient.invalidateQueries({ queryKey: gradesKey(sheetId) });
    },
    onError: () => setError('The grade could not be retired.'),
  });

  if (!user || !sheetId || !grades.data) return null;

  return (
    <section data-testid="grades-panel">
      <h2>Grades</h2>
      <table>
        <tbody>
          {grades.data.map((g) => (
            <tr key={g.grade} data-testid={`grade-row-${g.grade}`}>
              <td data-testid="grade-code">{g.grade}</td>
              <td>
                Retired: <span data-testid="grade-retired">{g.retired ? 'yes' : 'no'}</span>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <select
        data-testid="grade-retire-select"
        aria-label="Grade to retire"
        value={grade}
        onChange={(e) => {
          setGrade(e.target.value);
          setError('');
        }}
      >
        {(grades.data?.map((g) => g.grade) ?? [...GRADES]).map((g) => (
          <option key={g} value={g}>
            {g}
          </option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="grade-retire"
        disabled={retire.isPending}
        onClick={() => {
          setError('');
          retire.mutate(grade);
        }}
      >
        Retire grade
      </button>
      <input
        data-testid="grade-add-code"
        aria-label="New grade"
        placeholder="New grade"
        value={code}
        onChange={(e) => {
          setCode(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="grade-add"
        disabled={add.isPending}
        onClick={() => {
          setError('');
          const g = code.trim();
          if (!/^[A-Z]{1,3}$/.test(g) || grades.data?.some((x) => x.grade === g)) {
            setError('A grade is one to three capital letters, not yet a grade.');
            return;
          }
          add.mutate(g);
        }}
      >
        Add grade
      </button>
      {error && (
        <span data-testid="grade-error" role="alert">
          {error}
        </span>
      )}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 11.6, Component: Grades });
