import { useState } from 'react';
import { DATE } from '../claims/claims';
import { useAddPeriod } from './periods';

/** The form to add a period: a name, and a from and to date, both inclusive. */
export function PeriodForm({ sheet }: { sheet: string }) {
  const add = useAddPeriod(sheet);
  const [name, setName] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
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
        const f = { name: name.trim(), from: from.trim(), to: to.trim() };
        if (f.name === '' || f.to === '' || !DATE.test(f.from) || !DATE.test(f.to) || (f.from !== '' && f.to < f.from)) {
          setInvalid(true);
          return;
        }
        add.mutate(f, {
          onSuccess: () => {
            setName('');
            setFrom('');
            setTo('');
          },
        });
      }}
    >
      {field('period-form-name', 'Name', name, setName, 'name')}{' '}
      {field('period-form-from', 'From', from, setFrom, 'YYYY-MM-DD (blank: today)')}{' '}
      {field('period-form-to', 'To', to, setTo, 'YYYY-MM-DD')}{' '}
      <button type="submit" data-testid="period-form-submit" disabled={add.isPending}>
        Add period
      </button>
      {(invalid || add.isError) && (
        <p data-testid="period-form-error">
          {invalid
            ? 'A period needs a name and a to-date (YYYY-MM-DD) on or after its from-date.'
            : 'Could not add the period: its name is in use or its dates overlap another period.'}
        </p>
      )}
    </form>
  );
}
