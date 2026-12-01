import { useState } from 'react';
import { useSheet, useSheetDataReady, useSheetParam } from './session';
import { SheetToday } from './SheetToday';
import { AsOf, useAsOfRequests } from './AsOf';
import { Preview, usePreviewRequests } from './Preview';
import { SheetBody } from '../../slots/defs/sheetBody';

/** Choose a sheet by typing its id and loading it; the active sheet id shows once loaded. */
export function SheetPicker() {
  const [sheet, setSheet] = useSheetParam();
  const [input, setInput] = useState(sheet);
  useAsOfRequests(); // before the sheet is loaded: every request carries the screen's as-of date
  usePreviewRequests(); // ... and its preview date
  const loaded = useSheet();
  // the sheet shows as loaded only once its screens have read what they show
  const ready = useSheetDataReady(sheet);
  return (
    <section data-testid="sheet-picker">
      <form
        onSubmit={(e) => {
          e.preventDefault();
          const id = input.trim();
          if (id !== '') setSheet(id);
        }}
      >
        <label>
          Sheet{' '}
          <input data-testid="sheet-id-input" value={input} onChange={(e) => setInput(e.target.value)} />
        </label>{' '}
        <button type="submit" data-testid="sheet-load">
          Load
        </button>
      </form>
      {loaded.isError && <p data-testid="sheet-error">Could not load the sheet.</p>}
      {loaded.data && loaded.data.id === sheet && !loaded.isFetching && (
        <>
          <p>
            Sheet: {ready && <strong data-testid="sheet-current-id">{loaded.data.id}</strong>}
          </p>
          <SheetToday key={loaded.data.id} view={loaded.data} />
          <AsOf />
          <Preview />
          <SheetBody.Slot sheet={loaded.data.id} />
        </>
      )}
    </section>
  );
}
