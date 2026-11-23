import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { claimsKey } from '../claims/claims';

type Result = { added: number };

/** A paste box: lines of name,amount,date,note, each adding (or updating a matching DRAFT) and opening a claim.
 *  Every line is checked first; if any fails nothing is added. Shows how many lines went through. */
function PasteClaims({ sheetId, user }: { sheetId: string; user: string }) {
  const [text, setText] = useState('');
  const [added, setAdded] = useState<number | null>(null);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const paste = useMutation({
    mutationFn: (lines: string) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/paste`, { user, text: lines }),
    onSuccess: async (r) => {
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
      setAdded(r.added);
    },
    onError: () => setError('The pasted claims could not be added and opened; nothing was changed.'),
  });
  return (
    <section data-testid="paste-box">
      <h2>Paste claims</h2>
      <textarea
        data-testid="paste-claims"
        aria-label="Paste claims (name,amount,date,note per line)"
        placeholder="name,amount,date,note"
        rows={4}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          setError('');
        }}
      />
      <button
        type="button"
        data-testid="paste-submit"
        disabled={paste.isPending}
        onClick={() => {
          setError('');
          setAdded(null);
          once(() => paste.mutateAsync(text));
        }}
      >
        Add pasted claims
      </button>
      {' '}Added <span data-testid="paste-added">{added ?? ''}</span>
      {error && (
        <span role="alert" data-testid="paste-error">
          {error}
        </span>
      )}
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 16, Component: PasteClaims });
