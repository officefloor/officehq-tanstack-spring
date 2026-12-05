import type { ReactNode } from 'react';
import { asString, useSearchParam } from '../../url/useSearchParam';

/** The columns of the people list a user can switch off on their own screen. */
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
export type Column = (typeof COLUMNS)[number];


/** The columns this screen has switched off (URL search param `hideCols`, comma separated): every
 *  column is shown when the screen is first opened, and loading a sheet leaves the choice as it is. */
export function useHiddenColumns(): [Column[], (hidden: Column[]) => void] {
  const [raw, setRaw] = useSearchParam('hideCols', asString);
  const hidden = raw.split(',').filter((c): c is Column => (COLUMNS as readonly string[]).includes(c));
  return [hidden, (next) => setRaw(next.length ? next.join(',') : undefined)];
}

export function useColumnShown(column: Column): boolean {
  return !useHiddenColumns()[0].includes(column);
}

/** Renders its children only while the column is shown on this screen: a switched-off column has
 *  no cell at all. */
export function Col({ id, children }: { id: Column; children: ReactNode }) {
  return useColumnShown(id) ? <>{children}</> : null;
}
