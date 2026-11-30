import { useState } from 'react';
import { DATE } from '../claims/claims';
import { useGeneratePeriods } from './periods';

/** The form to generate monthly periods (named yyyy-mm) from a from-date's month to a to-date's month,
 *  with how many the last generate made. */
export function GeneratePeriods({ sheet }: { sheet: string }) {
  const generate = useGeneratePeriods(sheet);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    generate.reset();
  };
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
          setInvalid(true);
          return;
        }
        generate.mutate(f);
      }}
    >
      {field('period-generate-from', 'Generate months from', from, setFrom, 'YYYY-MM-DD (blank: today)')}{' '}
      {field('period-generate-to', 'to', to, setTo, 'YYYY-MM-DD')}{' '}
      <button type="submit" data-testid="period-generate" disabled={generate.isPending}>
        Generate periods
      </button>{' '}
      Made: <span data-testid="period-generated">{generate.isSuccess ? String(generate.data.made) : ''}</span>
      {(invalid || generate.isError) && (
        <p data-testid="period-generate-error">
          {invalid
            ? 'Generating periods needs a to-date (YYYY-MM-DD) on or after the from-date.'
            : 'Could not generate the periods: the to-date is before the from-date.'}
        </p>
      )}
    </form>
  );
}
