import { useState } from 'react';
import { PeopleTools } from '../../slots/defs/personRow';
import { COLUMNS, useHiddenColumns, useSetColumnShown } from './columns';

/** The user's column chooser: a checkbox per switchable column of the people list. */
function ColumnChooser({ user, sheet }: { user: string; sheet: string }) {
  const hidden = useHiddenColumns(user, sheet);
  const setShown = useSetColumnShown(user, sheet);
  const [error, setError] = useState('');
  const off = hidden.data?.hidden ?? [];
  return (
    <fieldset data-testid="columns-chooser">
      <legend>Columns</legend>
      {COLUMNS.map((c) => (
        <label key={c}>
          <input
            type="checkbox"
            data-testid={`column-${c}`}
            checked={!off.includes(c)}
            disabled={!hidden.isSuccess}
            onChange={(e) => {
              setError('');
              setShown(c, e.target.checked).catch(() => setError('Your columns could not be saved.'));
            }}
          />{' '}
          {c}
        </label>
      ))}
      {error && (
        <p role="alert" data-testid="columns-error">
          {error}
        </p>
      )}
    </fieldset>
  );
}

export const contribution = PeopleTools.fill({ order: 50, Component: ColumnChooser });
