import { useState } from 'react';
import { DATE } from '../claims/claims';
import { useAddPeriod } from './periods';

/** A cap as entered: a whole number of at least 1. */
const CAP = /^\d{1,6}$/;

/** The form to add a period: a name, a from and to date, both inclusive, and a cap on open claims per person (blank: none). */
export function PeriodForm({ sheet }: { sheet: string }) {
  const add = useAddPeriod(sheet);
  const [name, setName] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [cap, setCap] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    add.reset();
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
      data-testid="period-form"
      onSubmit={(e) => {
        e.preventDefault();
        changed();
        const f = { name: name.trim(), from: from.trim(), to: to.trim(), cap: cap.trim() };
        if (f.name === '' || f.to === '' || !DATE.test(f.from) || !DATE.test(f.to) || (f.from !== '' && f.to < f.from)
          || (f.cap !== '' && (!CAP.test(f.cap) || Number(f.cap) < 1))) {
          setInvalid(true);
          return;
        }
        add.mutate(f, {
          onSuccess: () => {
            setName('');
            setFrom('');
            setTo('');
            setCap('');
          },
        });
      }}
    >
      {field('period-form-name', 'Name', name, setName, 'name')}{' '}
      {field('period-form-from', 'From', from, setFrom, 'YYYY-MM-DD (blank: today)')}{' '}
      {field('period-form-to', 'To', to, setTo, 'YYYY-MM-DD')}{' '}
      {field('period-form-cap', 'Cap', cap, setCap, 'open claims per person (blank: none)')}{' '}
      <button type="submit" data-testid="period-form-submit" disabled={add.isPending}>
        Add period
      </button>
      {(invalid || add.isError) && (
        <p data-testid="period-form-error">
          {invalid
            ? 'A period needs a name and a to-date (YYYY-MM-DD) on or after its from-date; its cap, when given, a whole number of at least 1.'
            : 'Could not add the period: its name is in use or its dates overlap another period.'}
        </p>
      )}
    </form>
  );
}
