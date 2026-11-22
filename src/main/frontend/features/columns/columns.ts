import { useQuery, useQueryClient } from '@tanstack/react-query';
import { HttpError, getJsonNow } from '../../api/http';

/** The people-list columns a user can switch off, in the order the chooser lists them. */
export const COLUMNS = [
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
export type ColumnId = (typeof COLUMNS)[number];

/** Query key for a user's column choice on a sheet: per user, so another user's screen is unaffected. */
export const columnsKey = (user: string, sheet: string) => ['user', user, 'sheet', sheet, 'columns'] as const;
export const columnsPath = (user: string, sheet: string) =>
  `/api/users/${encodeURIComponent(user)}/sheets/${encodeURIComponent(sheet)}/columns`;

type ColumnsView = { hidden: string[] };

/** The user's switched-off columns on the sheet (none unless they chose otherwise). */
export function useHiddenColumns(user: string, sheet: string) {
  return useQuery({
    queryKey: columnsKey(user, sheet),
    queryFn: () => getJsonNow<ColumnsView>(columnsPath(user, sheet)),
  });
}

/** Whether the user's screen shows the column (every column until the choice is known). */
export function useColumnShown(user: string, sheet: string, column: ColumnId): boolean {
  const hidden = useHiddenColumns(user, sheet);
  return !(hidden.data?.hidden ?? []).includes(column);
}

// Saves go out one after another, so the store always ends with the last choice made.
let saving: Promise<unknown> = Promise.resolve();

/** Switches a column on or off for the user: shown at once, then saved. */
export function useSetColumnShown(user: string, sheet: string) {
  const queryClient = useQueryClient();
  return (column: ColumnId, shown: boolean) => {
    const key = columnsKey(user, sheet);
    const now = queryClient.getQueryData<ColumnsView>(key)?.hidden ?? [];
    const hidden = shown ? now.filter((c) => c !== column) : [...now.filter((c) => c !== column), column];
    queryClient.setQueryData<ColumnsView>(key, { hidden });
    saving = saving
      .catch(() => undefined)
      .then(async () => {
        // the as-of date the screen may show does not apply: this is the user's screen, not the sheet
        const res = await fetch(columnsPath(user, sheet), {
          method: 'PUT',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ hidden }),
        });
        if (!res.ok) throw new HttpError(`PUT ${columnsPath(user, sheet)} -> ${res.status}`, res.status);
      });
    return saving;
  };
}
