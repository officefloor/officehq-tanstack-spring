import { useState } from 'react';
import { HttpError } from '../../api/http';
import { AMOUNT, type Claim, DATE, useSaveClaim } from './claims';

/** A person's claim form: adds a claim, or, when `editing` is given, saves that claim's editor. */
export function ClaimForm({
  sheet,
  personId,
  editing,
  onDone,
}: {
  sheet: string;
  personId: number;
  editing?: Claim;
  onDone: () => void;
}) {
  const save = useSaveClaim(sheet, personId);
  const [amount, setAmount] = useState(editing?.amount ?? '');
  const [date, setDate] = useState(editing?.date ?? '');
  const [note, setNote] = useState(editing?.note ?? '');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    save.reset();
  };
  return (
    <form
      data-testid="claim-form"
      onSubmit={(e) => {
        e.preventDefault();
        changed();
        const f = { amount: amount.trim(), date: date.trim(), note };
        if (!AMOUNT.test(f.amount) || !DATE.test(f.date)) {
          setInvalid(true);
          return;
        }
        save.mutate(
          { id: editing?.id, ...f },
          {
            onSuccess: () => {
              if (editing) {
                onDone();
              } else {
                setAmount('');
                setDate('');
                setNote('');
              }
            },
          },
        );
      }}
    >
      <input
        data-testid="claim-form-amount"
        placeholder="Amount"
        size={8}
        value={amount}
        onChange={(e) => {
          setAmount(e.target.value);
          changed();
        }}
      />{' '}
      <input
        data-testid="claim-form-date"
        placeholder="YYYY-MM-DD (today)"
        size={12}
        value={date}
        onChange={(e) => {
          setDate(e.target.value);
          changed();
        }}
      />{' '}
      <input
        data-testid="claim-form-note"
        placeholder="Note"
        value={note}
        onChange={(e) => {
          setNote(e.target.value);
          changed();
        }}
      />{' '}
      <button type="submit" data-testid="claim-form-submit" disabled={save.isPending}>
        {editing ? 'Save claim' : 'Add claim'}
      </button>
      {(invalid || save.isError) && (
        <p data-testid="claim-form-error">
          {invalid
            ? 'An amount of 0.00 or more, with up to two decimals, is required; a date is YYYY-MM-DD.'
            : save.error instanceof HttpError && save.error.status === 423
              ? 'A claim dated inside a closed period cannot be added or changed.'
              : save.error instanceof HttpError && save.error.status === 422
                ? 'The person is retired; a claim cannot be dated after their retirement date.'
              : save.error instanceof HttpError && save.error.status === 409
                ? 'Only a DRAFT claim can be edited; to change it, void it and add a new one.'
                : 'Could not save the claim.'}
        </p>
      )}
    </form>
  );
}
