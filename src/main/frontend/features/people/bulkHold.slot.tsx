import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { DATE } from '../claims/claims';
import { useBulkHold } from './people';
import { clearSelectedPeople, useSelectedPeople } from './selection';
import { Fig } from '../locale/Fig';

/** Hold the selected people together, from a date (blank: the sheet's today) to an optional to-date
 *  (blank: open-ended): how many were held. */
function BulkHold({ sheet }: { sheet: string }) {
  const selected = useSelectedPeople(sheet);
  const bulk = useBulkHold(sheet);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    bulk.reset();
  };
  return (
    <section data-testid="bulk-hold-panel">
      <label>
        Hold selected from{' '}
        <input
          data-testid="bulk-hold-from"
          placeholder="YYYY-MM-DD (today)"
          size={12}
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            changed();
          }}
        />
      </label>{' '}
      <label>
        To{' '}
        <input
          data-testid="bulk-hold-to"
          placeholder="YYYY-MM-DD (open)"
          size={12}
          value={to}
          onChange={(e) => {
            setTo(e.target.value);
            changed();
          }}
        />
      </label>{' '}
      <button
        type="button"
        data-testid="bulk-hold"
        disabled={bulk.isPending}
        onClick={() => {
          changed();
          const f = from.trim();
          const t = to.trim();
          if (!DATE.test(f) || !DATE.test(t) || (f !== '' && t !== '' && t < f)) {
            setInvalid(true);
            return;
          }
          bulk.mutate(
            { ids: [...selected], from: f, to: t },
            { onSuccess: () => clearSelectedPeople(sheet) },
          );
        }}
      >
        Hold selected ({selected.size})
      </button>{' '}
      {bulk.isSuccess && (
        <span>
          Held <span data-testid="bulk-held"><Fig>{bulk.data.held}</Fig></span>
        </span>
      )}
      {(invalid || bulk.isError) && (
        <p data-testid="person-error">
          {invalid ? 'A hold is from YYYY-MM-DD to an optional later YYYY-MM-DD.' : 'Could not hold the selected people.'}
        </p>
      )}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 11.7, Component: BulkHold });
