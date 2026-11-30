import { useState } from 'react';
import { DATE } from '../claims/claims';
import { FISCAL_YEAR, useGenerateFiscalYear, useGeneratePeriods, useGenerateQuarters } from './periods';
import { Fig } from '../locale/Fig';

/** The form to generate monthly periods (named yyyy-mm) from a from-date's month to a to-date's month,
 *  or the twelve of a fiscal year, with how many the last generate made. */
export function GeneratePeriods({ sheet }: { sheet: string }) {
  const generate = useGeneratePeriods(sheet);
  const generateFy = useGenerateFiscalYear(sheet);
  const generateQ = useGenerateQuarters(sheet);
  const [qYear, setQYear] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [year, setYear] = useState('');
  const [invalid, setInvalid] = useState<'range' | 'fy' | 'quarters' | null>(null);
  const changed = () => {
    setInvalid(null);
    generate.reset();
    generateFy.reset();
    generateQ.reset();
  };
  const made = generate.isSuccess ? String(generate.data.made) : generateFy.isSuccess ? String(generateFy.data.made) : generateQ.isSuccess ? String(generateQ.data.made) : '';
  const busy = generate.isPending || generateFy.isPending || generateQ.isPending;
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
      <button type="submit" data-testid="period-generate" disabled={busy}>
        Generate periods
      </button>{' '}
      {field('period-generate-fy-year', 'or fiscal year FY', year, setYear, 'YYYY')}{' '}
      <button
        type="button"
        data-testid="period-generate-fy"
        disabled={busy}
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
      {field('period-generate-quarters-year', 'or quarters of year', qYear, setQYear, 'YYYY')}{' '}
      <button
        type="button"
        data-testid="period-generate-quarters"
        disabled={busy}
        onClick={() => {
          changed();
          const y = qYear.trim();
          if (!FISCAL_YEAR.test(y)) {
            setInvalid('quarters');
            return;
          }
          generateQ.mutate(y);
        }}
      >
        Generate quarters
      </button>{' '}
      Made: <span data-testid="period-generated"><Fig>{made}</Fig></span>
      {(invalid || generate.isError || generateFy.isError || generateQ.isError) && (
        <p data-testid="period-generate-error">
          {invalid === 'range'
            ? 'Generating periods needs a to-date (YYYY-MM-DD) on or after the from-date.'
            : invalid === 'fy'
              ? 'Generating a fiscal year needs its year (YYYY).'
              : invalid === 'quarters'
                ? 'Generating quarters needs their year (YYYY).'
                : generateQ.isError
                  ? 'Could not generate the quarters.'
                  : generateFy.isError
                ? 'Could not generate the fiscal year.'
                : 'Could not generate the periods: the to-date is before the from-date.'}
        </p>
      )}
    </form>
  );
}
