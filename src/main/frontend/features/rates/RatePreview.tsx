import { useState } from 'react';
import { BASE_GRADES as GRADES, useGradeCodes } from '../grades/grades';
import { PCT, useRatePreview } from './rates';
import { Fig } from '../locale/Fig';

/** Preview a candidate rate for a grade: how many OPEN and PENDING claims of people on that grade
 *  would show a different due, and the sum of the differences. Nothing is saved. */
export function RatePreview({ sheet }: { sheet: string }) {
  const grades = useGradeCodes(sheet);
  const preview = useRatePreview(sheet);
  const [grade, setGrade] = useState<string>(GRADES[0]);
  const [pct, setPct] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    preview.reset();
  };
  return (
    <form
      data-testid="rate-preview-form"
      onSubmit={(e) => {
        e.preventDefault();
        changed();
        const value = pct.trim();
        if (!PCT.test(value)) {
          setInvalid(true);
          return;
        }
        preview.mutate({ grade, pct: value });
      }}
    >
      <label>
        Preview grade{' '}
        <select
          data-testid="rate-preview-grade"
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
        Rate %{' '}
        <input
          data-testid="rate-preview-pct"
          placeholder="0.00"
          size={8}
          value={pct}
          onChange={(e) => {
            setPct(e.target.value);
            changed();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="rate-preview" disabled={preview.isPending}>
        Preview
      </button>
      {preview.isSuccess && (
        <span>
          {' '}
          Claims changed <span data-testid="rate-preview-count"><Fig>{preview.data.count}</Fig></span>, difference{' '}
          <span data-testid="rate-preview-diff"><Fig>{preview.data.diff}</Fig></span>
        </span>
      )}
      {(invalid || preview.isError) && (
        <p data-testid="rate-preview-error">
          {invalid ? 'A rate is a percent of 0.00 or more, with up to two decimals.' : 'Could not preview the rate.'}
        </p>
      )}
    </form>
  );
}
