import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet } from '../session/session';

/** A statement taken of a person: their due-total then (or n/a), claims counted, the sheet's today then. */
export type Statement = { id: number; personId: number; dueTotal: string; claims: number; date: string };

export const statementsKey = (sheet: string) => ['sheet', sheet, 'statements'] as const;

/** Every statement taken on the active sheet, each person's in the order they stand (last last). Kept under ['sheet', id]. */
export function useStatements() {
  const [sheet] = useCurrentSheet();
  return useQuery({
    queryKey: statementsKey(sheet),
    queryFn: () => getJson<Statement[]>(`/api/sheets/${encodeURIComponent(sheet)}/statements`),
    enabled: sheet !== '',
  });
}
