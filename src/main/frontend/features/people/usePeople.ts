import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, postJson, putJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

export type Grade = 'A' | 'B' | 'C';
export const GRADES: Grade[] = ['A', 'B', 'C'];

/** A person on the sheet as the server reports it. */
export type Person = { id: number; name: string; grade: Grade };
export type PersonInput = { name: string; grade: Grade };

const peoplePath = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/people`;
const peopleKey = (sheetId: string) => ['sheet', sheetId, 'people'];

/** The sheet's people in the order they were added, under ['sheet', id, 'people']. */
export function usePeople(sheetId: string) {
  return useQuery({ queryKey: peopleKey(sheetId), queryFn: () => getJson<Person[]>(peoplePath(sheetId)) });
}

/** Add a person (editId null) or save an existing one. */
export function useSavePerson(sheetId: string) {
  return useMutation({
    mutationFn: ({ id, input }: { id: number | null; input: PersonInput }) =>
      id === null
        ? postJson<Person>(peoplePath(sheetId), input)
        : putJson<Person>(`${peoplePath(sheetId)}/${id}`, input),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });
}
