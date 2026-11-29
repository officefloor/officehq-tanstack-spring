import { getJson } from '../../api/http';

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const treeKey = (sheet: string) => ['sheet', sheet, 'tree'] as const;

/** The other sheets of the sheet's tree: its ancestors, then its descendants; never the sheet itself. */
export const fetchTree = (sheet: string) => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheet)}/tree`);

/** Whether a name or alias contains the searched text, case ignored. */
export const matches = (text: string, names: string[]): boolean => {
  const key = text.trim().toLowerCase();
  return names.some((n) => n.toLowerCase().includes(key));
};
