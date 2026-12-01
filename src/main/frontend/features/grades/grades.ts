import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';

/** A grade on the sheet and whether it is retired (people on it keep it; no one can be given it). */
export type Grade = { grade: string; retired: boolean };

const gradesPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/grades`;

/** The sheet's grades, A to C, each with whether it is retired. */
export function useGrades(sheet: string) {
  return useQuery({
    queryKey: ['grades', sheet],
    queryFn: () => getJson<Grade[]>(gradesPath(sheet)),
  });
}

/** Retire a grade; one already retired is refused. */
export function useRetireGrade(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (grade: string) => postJson<Grade>(`${gradesPath(sheet)}/retire`, { user, grade }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['grades', sheet] }),
  });
}
