import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { GRADES, peopleKey } from '../people/people';
import type { Person } from '../people/people';
import { claimsKey } from '../claims/claims';

/** The query key for the people selected on the sheet; held only in the client's cache, so loading
 *  the sheet again (which resets everything under ['sheet', id]) clears the selection. */
const personSelectionKey = (sheetId: string) => ['sheet', sheetId, 'personSelection'] as const;

/** The ids of the selected people, and setters to change them. */
function usePersonSelection(sheetId: string) {
  const queryClient = useQueryClient();
  const key = personSelectionKey(sheetId);
  const selection = useQuery({
    queryKey: key,
    queryFn: () => [] as number[],
    initialData: [] as number[],
    staleTime: Infinity,
    gcTime: Infinity,
  });
  const set = (id: number, on: boolean) =>
    queryClient.setQueryData<number[]>(key, (prev = []) =>
      on ? (prev.includes(id) ? prev : [...prev, id]) : prev.filter((x) => x !== id),
    );
  const clear = () => queryClient.setQueryData<number[]>(key, []);
  return { ids: selection.data, set, clear };
}

function SelectHead() {
  return <th>Select</th>;
}

/** The checkbox that selects a person for the bulk actions on people. */
function PersonSelect({ sheetId, person }: { sheetId: string; user: string; person: Person }) {
  const { ids, set } = usePersonSelection(sheetId);
  return (
    <td>
      <input
        type="checkbox"
        data-testid="person-select"
        checked={ids.includes(person.id)}
        onChange={(e) => set(person.id, e.target.checked)}
      />
    </td>
  );
}

type Result = { changed: number };

/** Gives every selected person a grade from a date (blank: the sheet's today), in list order, each
 *  as the person form would save it; shows how many were changed. */
function BulkGrade({ sheetId, user }: { sheetId: string; user: string }) {
  const { ids, clear } = usePersonSelection(sheetId);
  const [grade, setGrade] = useState<string>('A');
  const [from, setFrom] = useState('');
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const apply = useMutation({
    mutationFn: (v: { ids: number[]; grade: string; from: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/people/bulk-grade`, {
        user,
        ids: v.ids,
        grade: v.grade,
        from: v.from === '' ? null : v.from,
      }),
    onSuccess: async (r) => {
      clear();
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]);
      setResult(r);
    },
    onError: () => setError('The selected people could not be given that grade.'),
  });
  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    setResult(null);
    once(() => apply.mutateAsync({ ids, grade, from }));
  };
  return (
    <form data-testid="bulk-grade-actions" onSubmit={submit}>
      <label>
        Grade selected{' '}
        <select
          data-testid="bulk-grade"
          value={grade}
          onChange={(e) => {
            setGrade(e.target.value);
            setError('');
          }}
        >
          {GRADES.map((g) => (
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
      <button type="submit" data-testid="bulk-grade-apply" disabled={apply.isPending}>
        Set grade ({ids.length})
      </button>
      {result && (
        <span>
          {' '}Changed <span data-testid="bulk-graded">{result.changed}</span>
        </span>
      )}
      {error && (
        <span role="alert" data-testid="bulk-grade-error">
          {error}
        </span>
      )}
    </form>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 1, Component: SelectHead }),
  PersonRow.fill({ order: 1, Component: PersonSelect }),
  SheetMain.fill({ order: 11, Component: BulkGrade }),
];
