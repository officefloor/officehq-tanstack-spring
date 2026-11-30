import { useState } from 'react';
import { DATE } from '../claims/claims';
import { FISCAL_YEAR, useGenerateFiscalYear, useGeneratePeriods } from './periods';
import { Fig } from '../locale/Fig';

/** The form to generate monthly periods (named yyyy-mm) from a from-date's month to a to-date's month,
 *  or the twelve of a fiscal year, with how many the last generate made. */
export function GeneratePeriods({ sheet }: { sheet: string }) {
  const generate = useGeneratePeriods(sheet);
  const generateFy = useGenerateFiscalYear(sheet);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [year, setYear] = useState('');
  const [invalid, setInvalid] = useState<'range' | 'fy' | null>(null);
  const changed = () => {
    setInvalid(null);
    generate.reset();
    generateFy.reset();
  };
  const made = generate.isSuccess ? String(generate.data.made) : generateFy.isSuccess ? String(generateFy.data.made) : '';
  const field = (testid: string, label: string, value: string, set: (v: string) => void, placeholder: string) => (
    <label>
      {label}{' '}
      <input
        data-testid={testid}
        placeholder={placeholder}
        size={12}
        value={value}
        onChange={(e) => {
          set(e.target.value);
          changed();
        }}
      />
    </label>
  );
  return (
    <form
      data-testid="period-generate-form"
      onSubmit={(e) => {
        e.preventDefault();
        changed();
        const f = { from: from.trim(), to: to.trim() };
        if (f.to === '' || !DATE.test(f.from) || !DATE.test(f.to) || (f.from !== '' && f.to < f.from)) {
          setInvalid('range');
          return;
        }
        generate.mutate(f);
      }}
    >
      {field('period-generate-from', 'Generate months from', from, setFrom, 'YYYY-MM-DD (blank: today)')}{' '}
      {field('period-generate-to', 'to', to, setTo, 'YYYY-MM-DD')}{' '}
      <button type="submit" data-testid="period-generate" disabled={generate.isPending || generateFy.isPending}>
        Generate periods
      </button>{' '}
      {field('period-generate-fy-year', 'or fiscal year FY', year, setYear, 'YYYY')}{' '}
      <button
        type="button"
        data-testid="period-generate-fy"
        disabled={generate.isPending || generateFy.isPending}
        onClick={() => {
          changed();
          const y = year.trim();
          if (!FISCAL_YEAR.test(y)) {
            setInvalid('fy');
            return;
          }
          generateFy.mutate(y);
        }}
      >
        Generate fiscal year
      </button>{' '}
      Made: <span data-testid="period-generated"><Fig>{made}</Fig></span>
      {(invalid || generate.isError || generateFy.isError) && (
        <p data-testid="period-generate-error">
          {invalid === 'range'
            ? 'Generating periods needs a to-date (YYYY-MM-DD) on or after the from-date.'
            : invalid === 'fy'
              ? 'Generating a fiscal year needs its year (YYYY).'
              : generateFy.isError
                ? 'Could not generate the fiscal year.'
                : 'Could not generate the periods: the to-date is before the from-date.'}
        </p>
      )}
    </form>
  );
}
