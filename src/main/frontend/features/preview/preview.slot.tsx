import { useState } from 'react';
import type { FormEvent } from 'react';
import { useNavigate } from '@tanstack/react-router';
import { useQueryClient } from '@tanstack/react-query';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { asString, useSearchParam } from '../../url/useSearchParam';

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

function validDate(s: string): boolean {
  if (!ISO_DATE.test(s)) return false;
  const [y, m, d] = s.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d));
  return dt.getUTCFullYear() === y && dt.getUTCMonth() === m - 1 && dt.getUTCDate() === d;
}

/**
 * The preview date of this screen: while set, every read of the sheet is answered as if the sheet's
 * today were that date, over the sheet's records as they stand (api/http sends it with every read);
 * every change still uses the sheet's real today. It lives in the URL (`preview`), so it belongs to
 * this screen only.
 */
function Preview() {
  const [preview] = useSearchParam('preview', asString);
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [input, setInput] = useState('');
  const [error, setError] = useState('');

  const apply = async (value: string | undefined) => {
    await navigate({
      to: '.',
      search: (prev: Record<string, unknown>) => {
        const next = { ...prev };
        if (value) next.preview = value;
        else delete next.preview;
        return next;
      },
      replace: true,
    });
    // Every read on the screen is answered anew, as of the preview date now set (or the real today).
    await queryClient.resetQueries();
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const date = input.trim();
    if (!validDate(date)) {
      setError('Type a date as YYYY-MM-DD.');
      return;
    }
    void apply(date);
  };

  const clear = () => {
    setError('');
    void apply(undefined);
  };

  return (
    <form onSubmit={submit} data-testid="preview-form">
      Preview as if today were: <strong data-testid="sheet-preview">{preview.replace(/^"|"$/g, '')}</strong>{' '}
      <input
        data-testid="preview-date"
        placeholder="YYYY-MM-DD"
        value={input}
        onChange={(e) => {
          setInput(e.target.value);
          setError('');
        }}
      />{' '}
      <button type="submit" data-testid="preview-set">
        Preview
      </button>{' '}
      <button type="button" data-testid="preview-clear" onClick={clear}>
        Clear
      </button>
      {error && (
        <p role="alert" data-testid="preview-error">
          {error}
        </p>
      )}
    </form>
  );
}

export const contribution = SheetPanels.fill({ order: -19, Component: Preview });
