import { useState } from 'react';
import { BASE_GRADES as GRADES, useGradeCodes } from '../grades/grades';
import { DATE } from '../claims/claims';
import { PCT, useSetRate, useWithdrawRate } from './rates';

/** The form to set a grade's rate; its error also reports a refused withdrawal (`withdraw`). */
export function RateForm({ sheet, withdraw }: { sheet: string; withdraw?: ReturnType<typeof useWithdrawRate> }) {
  const grades = useGradeCodes(sheet);
  const save = useSetRate(sheet);
  const [grade, setGrade] = useState<string>(GRADES[0]);
  const [pct, setPct] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    save.reset();
    withdraw?.reset();
  };
  return (
    <form
      data-testid="rate-form"
      onSubmit={(e) => {
        e.preventDefault();
        changed();
        const value = pct.trim();
        const fromValue = from.trim();
        const toValue = to.trim();
        if (!PCT.test(value) || !DATE.test(fromValue) || !DATE.test(toValue)
          || (fromValue !== '' && toValue !== '' && toValue < fromValue)) {
          setInvalid(true);
          return;
        }
        save.mutate({ grade, pct: value, from: fromValue, to: toValue }, { onSuccess: () => setPct('') });
      }}
    >
      <label>
        Grade{' '}
        <select
          data-testid="rate-form-grade"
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
          data-testid="rate-form-pct"
          placeholder="0.00"
          size={8}
          value={pct}
          onChange={(e) => {
            setPct(e.target.value);
            changed();
          }}
        />
      </label>{' '}
      <label>
        From{' '}
        <input
          data-testid="rate-form-from"
          placeholder="YYYY-MM-DD (blank: from the start)"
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
          data-testid="rate-form-to"
          placeholder="YYYY-MM-DD (blank: no end)"
          size={12}
          value={to}
          onChange={(e) => {
            setTo(e.target.value);
            changed();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="rate-form-submit" disabled={save.isPending}>
        Set rate
      </button>
      {(invalid || save.isError || withdraw?.isError) && (
        <p data-testid="rate-form-error">
          {withdraw?.isError && !invalid && !save.isError ? 'Could not withdraw the rate: only a steward may.' : invalid ? 'A rate is a percent of 0.00 or more, with up to two decimals; a from-date and a to-date are YYYY-MM-DD or blank, the to-date not before the from-date.' : 'Could not set the rate.'}
        </p>
      )}
    </form>
  );
}
