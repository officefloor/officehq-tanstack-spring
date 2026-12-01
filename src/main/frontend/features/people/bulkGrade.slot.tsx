import { useGradeCodes } from '../grades/grades';
import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { DATE } from '../claims/claims';
import { useBulkGrade } from './people';
import { clearSelectedPeople, useSelectedPeople } from './selection';
import { Fig } from '../locale/Fig';

/** Give the selected people a grade together, from a date (blank: the sheet's today): how many were changed. */
function BulkGrade({ sheet }: { sheet: string }) {
  const grades = useGradeCodes(sheet);
  const selected = useSelectedPeople(sheet);
  const bulk = useBulkGrade(sheet);
  const [grade, setGrade] = useState<string>('A');
  const [from, setFrom] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    bulk.reset();
  };
  return (
    <section data-testid="bulk-grade-panel">
      <label>
        Grade selected{' '}
        <select
          data-testid="bulk-grade"
          value={grade}
          onChange={(e) => {
            setGrade(e.target.value);
            changed();
          }}
        >
          {grades.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>
      </label>{' '}
      <label>
        From{' '}
        <input
          data-testid="bulk-grade-from"
          placeholder="YYYY-MM-DD (today)"
          size={12}
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            changed();
          }}
        />
      </label>{' '}
      <button
        type="button"
        data-testid="bulk-grade-apply"
        disabled={bulk.isPending}
        onClick={() => {
          changed();
          const f = from.trim();
          if (!DATE.test(f)) {
            setInvalid(true);
            return;
          }
          bulk.mutate(
            { ids: [...selected], grade, from: f },
            { onSuccess: () => clearSelectedPeople(sheet) },
          );
        }}
      >
        Grade selected ({selected.size})
      </button>{' '}
      {bulk.isSuccess && (
        <span>
          Changed <span data-testid="bulk-graded"><Fig>{bulk.data.changed}</Fig></span>
        </span>
      )}
      {(invalid || bulk.isError) && (
        <p data-testid="person-error">
          {invalid ? 'A from-date is YYYY-MM-DD, or blank for the sheet\'s today.' : 'Could not grade the selected people.'}
        </p>
      )}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 11.5, Component: BulkGrade });
