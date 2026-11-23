import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** The people-list columns a user may switch off, in the order the chooser lists them. */
export const PEOPLE_COLUMNS = [
  'claimed',
  'due-total',
  'excess',
  'statement-count',
  'stated-total',
  'statement-date',
  'overdue-count',
  'overdue-total',
  'patrons',
  'backing',
  'hold',
  'retired',
  'terms',
  'contact',
  'aliases',
] as const;
export type PeopleColumn = (typeof PEOPLE_COLUMNS)[number];

export type ColumnsView = { hidden: PeopleColumn[] };

/** The query key for a user's columns; loading the sheet resets everything under ['sheet', id]. */
export const columnsKey = (sheetId: string, user: string) => ['sheet', sheetId, 'columns', user] as const;

/** The columns the signed-in user has switched off on the sheet. */
export function useColumns(sheetId: string, user: string) {
  return useQuery({
    queryKey: columnsKey(sheetId, user),
    queryFn: () =>
      getJson<ColumnsView>(
        `/api/sheets/${encodeURIComponent(sheetId)}/columns?user=${encodeURIComponent(user)}`,
      ),
  });
}

/** Whether the user's screen shows a column: every column is shown unless switched off. Only the
 *  cell goes; the figures behind it, and every total built from them, are unaffected. */
export function useShowsColumn(sheetId: string, user: string): (column: PeopleColumn) => boolean {
  const hidden = useColumns(sheetId, user).data?.hidden ?? [];
  return (column) => !hidden.includes(column);
}
