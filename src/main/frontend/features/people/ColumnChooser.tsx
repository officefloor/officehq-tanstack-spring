import { COLUMNS, useHiddenColumns } from './columns';

/** A checkbox per column of the people list: which ones this user's screen shows. */
export function ColumnChooser() {
  const [hidden, setHidden] = useHiddenColumns();
  return (
    <fieldset>
      <legend>Columns</legend>
      {COLUMNS.map((c) => (
        <label key={c}>
          <input
            type="checkbox"
            data-testid={`column-${c}`}
            checked={!hidden.includes(c)}
            onChange={(e) => {
              const next = e.target.checked ? hidden.filter((h) => h !== c) : [...hidden, c];
              setHidden(next.length === 0 ? undefined : next);
            }}
          />{' '}
          {c}
        </label>
      ))}
    </fieldset>
  );
}
