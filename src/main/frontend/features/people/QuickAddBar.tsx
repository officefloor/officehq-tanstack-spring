import { useState, type FormEvent } from 'react';
import { HttpError } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { useQuickAdd } from './useQuickAdd';

/** The quick-add bar on the people list: a name and an amount make a draft claim for that person. */
export function QuickAddBar({ sheetId }: { sheetId: string }) {
  const quickAdd = useQuickAdd(sheetId);
  const submitOnce = useSubmitOnce(quickAdd);
  const [name, setName] = useState('');
  const [amount, setAmount] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitOnce(
      { name, amount },
      {
        onSuccess: () => {
          setName('');
          setAmount('');
        },
      },
    );
  };

  return (
    <form data-testid="quick-add" onSubmit={submit}>
      <label>
        Name{' '}
        <input
          data-testid="quick-name"
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            quickAdd.reset();
          }}
        />
      </label>{' '}
      <label>
        Amount{' '}
        <input
          data-testid="quick-amount"
          inputMode="decimal"
          value={amount}
          onChange={(e) => {
            setAmount(e.target.value);
            quickAdd.reset();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="quick-submit" disabled={quickAdd.isPending}>
        Quick add
      </button>
      {quickAdd.isError && (
        <p role="alert" data-testid="quick-error">
          {quickAdd.error instanceof HttpError && quickAdd.error.status === 409
            ? 'That claim cannot be added: its due-by is in a closed period, or the name was just taken.'
            : 'Enter a name and an amount (a number with up to two decimals, 0.00 or more).'}
        </p>
      )}
    </form>
  );
}
