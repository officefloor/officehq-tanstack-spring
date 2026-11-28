import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { useVoidReasons, voidReasonsKey } from './claims';

// The sheet's void reasons, in the order they were added, and the entry that adds one (trimmed; a blank one or one
// already on the list is refused). While the list is not empty, voiding a claim needs a reason chosen from it.
function VoidReasons({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const reasons = useVoidReasons(sheet);
  const [text, setText] = useState('');

  const submitOnce = useSubmitOnce();
  const add = useMutation({
    mutationFn: (r: string) => {
      if (r === '' || (reasons.data ?? []).includes(r)) return Promise.reject(new Error('void reason'));
      return postJson<string[]>(`/api/sheets/${encodeURIComponent(sheet)}/void-reasons`, { reason: r });
    },
    onSuccess: async () => {
      setText('');
      await qc.invalidateQueries({ queryKey: voidReasonsKey(sheet) });
    },
  });

  return (
    <section data-testid="void-reasons">
      <h2>Void reasons</h2>
      <ul data-testid="void-reason-list">
        {(reasons.data ?? []).map((r) => (
          <li key={r} data-testid={`void-reason-row-${r}`}>
            <span data-testid="void-reason-row-text">{r}</span>
          </li>
        ))}
      </ul>
      <form
        data-testid="void-reason-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            add.reset();
            return add.mutateAsync(text.trim());
          });
        }}
      >
        <input
          data-testid="void-reason-text"
          placeholder="Void reason"
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            add.reset();
          }}
        />{' '}
        <button type="submit" data-testid="void-reason-add" disabled={add.isPending}>
          Add void reason
        </button>
        {add.isError && (
          <span data-testid="void-reason-error" role="alert">
            {' '}Enter a void reason that is not blank and not already on the list.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = HomePage.fill({ order: 6.5, Component: VoidReasons });
