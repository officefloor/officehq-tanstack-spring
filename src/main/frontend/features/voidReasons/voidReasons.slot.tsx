import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useAddVoidReason, useVoidReasons } from './voidReasons';

/** The sheet's void reasons (while there are any, voiding a claim needs one of them) and the entry to add one. */
function VoidReasons({ sheet }: { sheet: string }) {
  const reasons = useVoidReasons(sheet);
  const add = useAddVoidReason(sheet);
  const [text, setText] = useState('');
  const [blank, setBlank] = useState(false);
  const changed = () => {
    setBlank(false);
    add.reset();
  };
  return (
    <section data-testid="void-reasons">
      <h2>Void reasons</h2>
      <form
        data-testid="void-reason-form"
        onSubmit={(e) => {
          e.preventDefault();
          changed();
          const value = text.trim();
          if (value === '') {
            setBlank(true);
            return;
          }
          add.mutate(value, { onSuccess: () => setText('') });
        }}
      >
        <label>
          Reason{' '}
          <input
            data-testid="void-reason-text"
            size={20}
            value={text}
            onChange={(e) => {
              setText(e.target.value);
              changed();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="void-reason-add" disabled={add.isPending}>
          Add reason
        </button>
        {(blank || add.isError) && (
          <p data-testid="void-reason-error">
            {blank ? 'A void reason cannot be blank.' : 'Could not add the reason: is it already on the list?'}
          </p>
        )}
      </form>
      {reasons.isError && <p data-testid="void-reasons-error">Could not load the void reasons.</p>}
      <ul data-testid="void-reasons-list">
        {(reasons.data ?? []).map((r) => (
          <li key={r} data-testid={`void-reason-row-${r}`}>
            {r}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 5.6, Component: VoidReasons });
