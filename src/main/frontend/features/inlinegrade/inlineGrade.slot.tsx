import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useGradeCodes } from '../grades/grades';
import { postJson } from '../../api/http';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { peopleKey } from '../people/people';
import type { Person } from '../people/people';
import { claimsKey } from '../claims/claims';
import { useRowError } from '../people/rowError';

function InlineGradeHead() {
  return <th>Set grade</th>;
}

/** A grade select and a save button on the person's row: saves the chosen grade from the sheet's
 *  today exactly as the person form would, sending the version of the person the row shows. */
function PersonInlineGrade({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const gradeCodes = useGradeCodes(sheetId);
  const [grade, setGrade] = useState<string>(person.grade);
  const { error, setError, act } = useRowError(person.id);
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const save = useMutation({
    mutationFn: (v: { grade: string; version: number }) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/grade`, {
        user,
        grade: v.grade,
        version: v.version,
      }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]);
    },
    onError: () => setError('That grade could not be saved.'),
  });
  return (
    <td>
      <select
        data-testid="person-inline-grade"
        value={grade}
        onChange={(e) => {
          setGrade(e.target.value);
          setError('');
        }}
      >
        {gradeCodes.map((g) => (
          <option key={g} value={g}>
            {g}
          </option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="person-inline-grade-save"
        disabled={save.isPending}
        onClick={() => {
          act();
          once(() => save.mutateAsync({ grade, version: person.version }));
        }}
      >
        Save grade
      </button>
      {error && (
        <span role="alert" data-testid="person-error">
          {error}
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 3, Component: InlineGradeHead }),
  PersonRow.fill({ order: 3, Component: PersonInlineGrade }),
];
