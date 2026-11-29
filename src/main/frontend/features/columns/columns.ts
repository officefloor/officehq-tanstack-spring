import { useSession } from '../session/session';

/** The people-list columns a user can switch off on their screen, in the order the chooser lists them. */
export const COLUMNS = [
  'claimed', 'due-total', 'excess', 'statement-count', 'stated-total', 'statement-date', 'overdue-count',
  'overdue-total', 'patrons', 'backing', 'hold', 'retired', 'terms', 'contact', 'aliases',
] as const;
export type ColumnKey = (typeof COLUMNS)[number];

/** Whether the signed-in user's screen shows this people-list column (every one does unless they switched it off).
 *  Display only: a column switched off has no cell; totals and every other figure are unaffected. */
export function useColumnShown(key: ColumnKey): boolean {
  const session = useSession();
  return !(session.data?.hiddenColumns ?? []).includes(key);
}
