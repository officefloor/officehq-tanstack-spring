import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { COLUMNS, useHiddenColumns } from './columns';

// The column chooser: a checkbox per column of the people list, for this user's screen only.
function ColumnChooser() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const [hidden, setHidden] = useHiddenColumns();

  if (!user || !sheet.data) return null;

  return (
    <fieldset data-testid="columns">
      <legend>Columns</legend>
      {COLUMNS.map((c) => (
        <label key={c}>
          <input
            type="checkbox"
            data-testid={`column-${c}`}
            checked={!hidden.includes(c)}
            onChange={(e) =>
              setHidden(e.target.checked ? hidden.filter((h) => h !== c) : [...hidden, c])
            }
          />{' '}
          {c}{' '}
        </label>
      ))}
    </fieldset>
  );
}

export const contribution = HomeMain.fill({ order: 6, Component: ColumnChooser });
