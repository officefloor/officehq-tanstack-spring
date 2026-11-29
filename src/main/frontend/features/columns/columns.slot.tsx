import { useMutation, useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { AppBar } from '../../slots/defs/appBar';
import { sessionKey, useSession, type Session } from '../session/session';
import { COLUMNS, type ColumnKey } from './columns';

// The signed-in user's column chooser: a checkbox per people-list column (saved per user, display only).
function ColumnChooser() {
  const qc = useQueryClient();
  const session = useSession();
  const hidden = session.data?.hiddenColumns ?? [];
  const save = useMutation({
    mutationFn: ({ key, shown }: { key: ColumnKey; shown: boolean }) =>
      putJson<Session>(`/api/session/columns/${key}`, { shown }),
    onError: () => qc.invalidateQueries({ queryKey: sessionKey }),
  });

  if (!session.data?.user) return null;
  const toggle = (key: ColumnKey, shown: boolean) => {
    // shown at once; each column is saved on its own, so quick clicks never overwrite one another
    qc.setQueryData<Session>(sessionKey, (s) => s && {
      ...s,
      hiddenColumns: shown
        ? (s.hiddenColumns ?? []).filter((k) => k !== key)
        : [...(s.hiddenColumns ?? []).filter((k) => k !== key), key],
    });
    save.mutate({ key, shown });
  };
  return (
    <span data-testid="columns-form">
      {' '}Columns:
      {COLUMNS.map((key) => (
        <label key={key}>
          {' '}
          <input
            type="checkbox"
            data-testid={`column-${key}`}
            checked={!hidden.includes(key)}
            onChange={(e) => toggle(key, e.target.checked)}
          />
          {key}
        </label>
      ))}
    </span>
  );
}

export const contribution = AppBar.fill({ order: 6, Component: ColumnChooser });
