import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { useAddVoidReason, useVoidReasons } from './useVoidReasons';

/** The sheet's void reasons and the entry that adds one. While the list is not empty, voiding a
 *  claim needs a reason chosen from it. */
function VoidReasons({ sheetId }: { sheetId: string }) {
  const reasons = useVoidReasons(sheetId).data ?? [];
  const add = useAddVoidReason(sheetId);
  const submitOnce = useSubmitOnce(add);
  const [text, setText] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    add.reset();
    submitOnce(text, { onSuccess: () => setText('') });
  };

  return (
    <section data-testid="void-reasons">
      <h2>Void reasons</h2>
      <form data-testid="void-reason-form" onSubmit={submit}>
        <label>
          Reason{' '}
          <input
            data-testid="void-reason-text"
            value={text}
            onChange={(e) => {
              setText(e.target.value);
              add.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="void-reason-add" disabled={add.isPending}>
          Add reason
        </button>
        {add.isError && (
          <p role="alert" data-testid="void-reason-error">
            Enter a reason that is not blank and not already on the list.
          </p>
        )}
      </form>
      <ul data-testid="void-reason-list">
        {reasons.map((r) => (
          <li key={r.reason} data-testid={`void-reason-row-${r.reason}`}>
            {r.reason}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetView.fill({ order: 6.6, Component: VoidReasons });
