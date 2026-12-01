import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { useDelegate, useDelegations } from './useAccess';

/** The steward role's delegations, and the form a steward delegates it with. */
function Delegations({ sheetId }: { sheetId: string }) {
  const delegations = useDelegations(sheetId).data ?? [];
  const save = useDelegate(sheetId);
  const submitOnce = useSubmitOnce(save);
  const [user, setUser] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitOnce({ user, from, to });
  };

  const field = (testid: string, label: string, value: string, set: (v: string) => void, placeholder?: string) => (
    <label>
      {label}{' '}
      <input
        data-testid={testid}
        placeholder={placeholder}
        value={value}
        onChange={(e) => {
          set(e.target.value);
          save.reset();
        }}
      />
    </label>
  );

  return (
    <section data-testid="delegations">
      <h2>Delegations</h2>
      <p>A steward may let a user act as a steward from one date to another, inclusive, by the sheet's today.</p>
      <form data-testid="delegate-form" onSubmit={submit}>
        {field('delegate-user', 'User', user, setUser)}{' '}
        {field('delegate-from', 'From', from, setFrom, 'yyyy-mm-dd (blank: today)')}{' '}
        {field('delegate-to', 'To', to, setTo, 'yyyy-mm-dd (blank: from)')}{' '}
        <button type="submit" data-testid="delegate-submit" disabled={save.isPending}>
          Delegate
        </button>
        {save.isError && (
          <p role="alert" data-testid="delegate-error">
            Only a steward may delegate, to a user name, with a to-date on or after the from-date.
          </p>
        )}
      </form>
      <ul data-testid="delegate-list">
        {delegations.map((d) => (
          <li key={d.id} data-testid="delegate-line">
            <span data-testid="delegate-line-user">{d.user}</span>{' '}
            <span data-testid="delegate-line-from">{d.from}</span> to{' '}
            <span data-testid="delegate-line-to">{d.to}</span> for{' '}
            <span data-testid="delegate-line-by">{d.by}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetView.fill({ order: 8, Component: Delegations });
