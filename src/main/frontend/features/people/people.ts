import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { getJson, postJson, putJson } from '../../api/http';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { useCurrentUser } from '../session/session';

export const GRADES = ['A', 'B', 'C'] as const;

/** A person; `version` is raised on every save, and an editor's save names the version it loaded. */
export type Person = { id: number; name: string; grade: string; version: number };
export type PersonFields = { name: string; grade: string };

const peoplePath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/people`;

/** Which person's editor is open (their id), or '' when the form adds a new person. */
export const useEditingPerson = () => useSearchParam('editPerson', asString);

/** The sheet's people, in the order they were added. */
export function usePeople(sheet: string) {
  return useQuery({
    queryKey: ['people', sheet],
    queryFn: () => getJson<Person[]>(peoplePath(sheet)),
  });
}

/** Add a person (no id) or save an existing one's editor, from the version of the person it loaded.
 *  The server refuses an editor's save with 412 when someone else has saved the person since. */
export function useSavePerson(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: ({ id, version, ...f }: PersonFields & { id?: number; version?: number }) =>
      id === undefined
        ? postJson<Person>(peoplePath(sheet), { user, ...f })
        : putJson<Person>(`${peoplePath(sheet)}/${id}`, { user, version, ...f }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['people', sheet] }),
  });
}
