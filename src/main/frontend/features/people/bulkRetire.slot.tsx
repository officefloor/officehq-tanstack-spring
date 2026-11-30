import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { DATE } from '../claims/claims';
import { useBulkRetire } from './people';
import { clearSelectedPeople, useSelectedPeople } from './selection';
import { Fig } from '../locale/Fig';

/** Retire the selected people together, from a date (blank: the sheet's today): how many were retired. */
function BulkRetire({ sheet }: { sheet: string }) {
  const selected = useSelectedPeople(sheet);
  const bulk = useBulkRetire(sheet);
  const [date, setDate] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    bulk.reset();
  };
  return (
    <section data-testid="bulk-retire-panel">
      <label>
        Retire selected from{' '}
        <input
          data-testid="bulk-retire-date"
          placeholder="YYYY-MM-DD (today)"
          size={12}
          value={date}
          onChange={(e) => {
            setDate(e.target.value);
            changed();
          }}
        />
      </label>{' '}
      <button
        type="button"
        data-testid="bulk-retire"
        disabled={bulk.isPending}
        onClick={() => {
          changed();
          const d = date.trim();
          if (!DATE.test(d)) {
            setInvalid(true);
            return;
          }
          bulk.mutate({ ids: [...selected], date: d }, { onSuccess: () => clearSelectedPeople(sheet) });
        }}
      >
        Retire selected ({selected.size})
      </button>{' '}
      {bulk.isSuccess && (
        <span>
          Retired <span data-testid="bulk-retired"><Fig>{bulk.data.retired}</Fig></span>
        </span>
      )}
      {(invalid || bulk.isError) && (
        <p data-testid="person-error">
          {invalid ? 'A retirement date is YYYY-MM-DD, or blank for the sheet\'s today.' : 'Could not retire the selected people.'}
        </p>
      )}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 11.6, Component: BulkRetire });
