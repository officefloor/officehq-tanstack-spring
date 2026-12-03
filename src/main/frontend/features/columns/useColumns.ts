import { useQuery } from '@tanstack/react-query';
import { getCurrentJson, putJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';
import { useSession } from '../session/useSession';

/**
 * The people-list columns a user may switch off on their screen, keyed as their checkbox
 * (`column-<key>`) and the cell they hide (`person-<key>`). A column switched off has no cell on
 * the screen; no figure, total, header or summary changes.
 */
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
export type ColumnKey = (typeof COLUMNS)[number];

type ColumnsView = { hidden: string[] };

const columnsKey = (user: string | null | undefined, sheetId: string) => ['columns', user ?? '', sheetId];
const columnsPath = (sheetId: string) => `/api/session/columns?sheet=${encodeURIComponent(sheetId)}`;

// Saves go one after another, each with the whole choice as it stands, so the last choice made is
// the one stored; a read waits for the saves before it.
let saving: Promise<unknown> = Promise.resolve();

/** The columns the signed-in user has switched off on this sheet (saved per user and sheet on the server). */
export function useHiddenColumns(sheetId: string): string[] {
  const { data: session } = useSession();
  const user = session?.user;
  const { data } = useQuery({
    queryKey: columnsKey(user, sheetId),
    queryFn: async () => {
      await saving.catch(() => undefined);
      return getCurrentJson<ColumnsView>(columnsPath(sheetId));
    },
    enabled: !!user,
  });
  return data?.hidden ?? [];
}

/** Whether the signed-in user's screen shows this column of the people list. */
export function useColumnShown(sheetId: string, key: ColumnKey): boolean {
  return !useHiddenColumns(sheetId).includes(key);
}

/** Switch a column on or off: shown at once, saved for the user behind it. */
export function useSetColumnShown(sheetId: string) {
  const { data: session } = useSession();
  const user = session?.user;
  return (key: ColumnKey, shown: boolean) => {
    const qk = columnsKey(user, sheetId);
    const current = queryClient.getQueryData<ColumnsView>(qk)?.hidden ?? [];
    const hidden = shown ? current.filter((k) => k !== key) : [...current.filter((k) => k !== key), key];
    queryClient.setQueryData<ColumnsView>(qk, { hidden });
    saving = saving
      .catch(() => undefined)
      .then(() => putJson<ColumnsView>(columnsPath(sheetId), { hidden }))
      .catch(() => {
        void queryClient.invalidateQueries({ queryKey: qk });
      });
  };
}
