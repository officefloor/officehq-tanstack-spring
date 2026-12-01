import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { usePasteClaims } from './usePasteClaims';

/**
 * The paste box: one claim per line as name,amount,date,note. Shows how many were added; the
 * count is cleared as soon as the button is pressed again, the error as soon as the box changes.
 */
function PasteClaims({ sheetId }: { sheetId: string }) {
  const paste = usePasteClaims(sheetId);
  const submitOnce = useSubmitOnce(paste);
  const [text, setText] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitOnce(text);
  };

  return (
    <form data-testid="paste-box" onSubmit={submit}>
      <label>
        Paste claims (name,amount,date,note per line){' '}
        <textarea
          data-testid="paste-claims"
          rows={4}
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            paste.reset();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="paste-submit" disabled={paste.isPending}>
        Add pasted claims
      </button>
      {paste.isSuccess && (
        <>
          {' '}
          Added <strong data-testid="paste-added">{paste.data.added}</strong>
        </>
      )}
      {paste.isError && (
        <p role="alert" data-testid="paste-error">
          Nothing was added: every line needs a name on the sheet and a claim the claim form would accept.
        </p>
      )}
    </form>
  );
}

export const contribution = SheetView.fill({ order: 14, Component: PasteClaims });
