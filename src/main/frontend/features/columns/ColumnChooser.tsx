import { COLUMNS, useHiddenColumns, useSetColumnShown } from './useColumns';

/** A checkbox per people-list column: which of them the signed-in user's screen shows. */
export function ColumnChooser({ sheetId }: { sheetId: string }) {
  const hidden = useHiddenColumns(sheetId);
  const setShown = useSetColumnShown(sheetId);
  return (
    <fieldset data-testid="columns">
      <legend>Columns</legend>
      {COLUMNS.map((key) => (
        <label key={key}>
          <input
            type="checkbox"
            data-testid={`column-${key}`}
            checked={!hidden.includes(key)}
            onChange={(e) => setShown(key, e.target.checked)}
          />{' '}
          {key}{' '}
        </label>
      ))}
    </fieldset>
  );
}
