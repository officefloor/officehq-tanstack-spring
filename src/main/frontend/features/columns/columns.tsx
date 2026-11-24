import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { asUser, getJsonNow, putJson } from '../../api/http';
import { useCurrentUser } from '../session/session';

/** The people-list columns a user may switch off, in the order the chooser lists them. */
export const COLUMNS = [
  'claimed', 'due-total', 'statement-count', 'stated-total', 'statement-date', 'overdue-count',
  'overdue-total', 'patrons', 'backing', 'hold', 'retired', 'terms', 'contact', 'aliases', 'excess',
] as const;
export type ColumnId = (typeof COLUMNS)[number];

type ColumnsView = { hidden: string[] };

const path = '/api/session/columns';
export const columnsKey = (user: string) => ['user-columns', user] as const;

/** Whether the signed-in user's screen shows a column: every column shows unless switched off
 *  (and while the choice is still loading). Saved per user, not per sheet. */
export function useShowsColumn(): (c: ColumnId) => boolean {
  const [user] = useCurrentUser();
  const q = useQuery({
    queryKey: columnsKey(user),
    queryFn: () => getJsonNow<ColumnsView>(path, asUser(user)),
    enabled: user !== '',
  });
  const hidden = new Set(user !== '' && q.data ? q.data.hidden : []);
  return (c) => !hidden.has(c);
}

/** A checkbox per column: checked shows it on this user's screen. Writes nothing to the audit file. */
export function ColumnChooser() {
  const [user] = useCurrentUser();
  const shows = useShowsColumn();
  const queryClient = useQueryClient();
  const save = useMutation({
    mutationFn: ({ column, shown }: { column: ColumnId; shown: boolean }) =>
      putJson<ColumnsView>(`${path}/${column}`, { shown }, asUser(user)),
    onMutate: ({ column, shown }) => {
      // Shown at once; each column is saved on its own, so saves of different columns never clash.
      queryClient.setQueryData<ColumnsView>(columnsKey(user), (old) => {
        const rest = (old?.hidden ?? []).filter((c) => c !== column);
        return { hidden: shown ? rest : [...rest, column] };
      });
    },
    onError: () => queryClient.invalidateQueries({ queryKey: columnsKey(user) }),
  });
  if (!user) return null;
  return (
    <fieldset>
      <legend>Columns</legend>
      {COLUMNS.map((c) => (
        <label key={c}>
          <input
            type="checkbox"
            data-testid={`column-${c}`}
            checked={shows(c)}
            onChange={(e) => save.mutate({ column: c, shown: e.target.checked })}
          />
          {c}{' '}
        </label>
      ))}
    </fieldset>
  );
}
