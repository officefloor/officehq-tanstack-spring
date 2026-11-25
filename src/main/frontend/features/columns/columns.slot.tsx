import { SheetBody } from '../../slots/defs/sheetBody';
import { COLUMNS, useChooseColumn, useColumnShown } from './useColumns';

/** A checkbox per column of the people list: which of them this user's screen shows. */
function ColumnChooser({ sheetId, user }: { sheetId: string; user: string }) {
  const shown = useColumnShown(sheetId, user);
  const choose = useChooseColumn(sheetId, user);
  return (
    <fieldset data-testid="columns-chooser">
      <legend>Columns shown</legend>
      {COLUMNS.map((c) => (
        <label key={c}>
          <input
            type="checkbox"
            data-testid={`column-${c}`}
            checked={shown(c)}
            onChange={(e) => choose.mutate({ column: c, shown: e.target.checked })}
          />{' '}
          {c}{' '}
        </label>
      ))}
    </fieldset>
  );
}

export const contribution = SheetBody.fill({ order: 9.9, Component: ColumnChooser });
