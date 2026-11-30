import { useSearchParam } from '../../url/useSearchParam';

/** The columns of the people list a user may switch off on their own screen. */
export const COLUMNS = [
  'claimed', 'due-total', 'statement-count', 'stated-total', 'statement-date', 'overdue-count',
  'overdue-total', 'patrons', 'backing', 'hold', 'retired', 'terms', 'contact', 'aliases',
] as const;
export type Column = (typeof COLUMNS)[number];

/** The columns switched off on this user's screen (kept in the URL, so loading a sheet leaves them). */
const asHidden = (raw: unknown): Column[] => {
  const s = typeof raw === 'string' ? raw : Array.isArray(raw) ? raw.join(',') : '';
  return s.split(',').filter((c): c is Column => (COLUMNS as readonly string[]).includes(c));
};

export const useHiddenColumns = () => useSearchParam('hideCols', asHidden);

/** Whether the column shows on this screen. */
export function useColumnShown(): (c: Column) => boolean {
  const [hidden] = useHiddenColumns();
  return (c) => !hidden.includes(c);
}
