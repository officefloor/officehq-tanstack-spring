import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet } from '../session/session';

// The sheet's claim templates, by name: each an amount and a note a claim made from it takes.

export type TemplateRow = { id: number; name: string; amount: string; note: string };

export const templatesKey = (sheet: string) => ['sheet', sheet, 'templates'] as const;

export function useTemplates() {
  const [sheet] = useCurrentSheet();
  return useQuery({
    queryKey: templatesKey(sheet),
    queryFn: () => getJson<TemplateRow[]>(`/api/sheets/${encodeURIComponent(sheet)}/templates`),
    enabled: sheet !== '',
  });
}
