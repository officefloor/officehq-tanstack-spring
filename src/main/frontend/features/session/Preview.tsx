import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { setRequestPreview } from '../../api/http';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { useSheetParam } from './session';

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

/** The screen's preview date: '' when none. It belongs to this user's screen (the URL), not the sheet. */
export const usePreviewParam = () => useSearchParam('preview', asString);

/** Start every request off with the preview date the screen opened with (its URL); from then on the
 *  preview control keeps them in step as it sets and clears it. Call before any request is made. */
export function usePreviewRequests(): void {
  const [preview] = usePreviewParam();
  useState(() => setRequestPreview(preview));
}

/** Set or clear the preview date: while one is set, every figure on the screen is worked out as if the
 *  sheet's today were that date, over the sheet's current records (the server answers its reads so);
 *  every change still uses the sheet's real today. */
export function Preview() {
  const [preview, setPreview] = usePreviewParam();
  const [sheet] = useSheetParam();
  const [input, setInput] = useState('');
  const client = useQueryClient();
  const apply = (date: string) => {
    setRequestPreview(date);
    setPreview(date === '' ? undefined : date);
    // re-load the sheet, which re-reads everything kept under it
    void client.resetQueries({ queryKey: ['sheet', sheet], exact: true });
  };
  return (
    <form
      data-testid="preview-form"
      onSubmit={(e) => {
        e.preventDefault();
        const date = input.trim();
        if (ISO_DATE.test(date) && !Number.isNaN(Date.parse(date))) apply(date);
      }}
    >
      Preview: <strong data-testid="sheet-preview">{preview}</strong>{' '}
      <label>
        Preview as if today were{' '}
        <input
          data-testid="preview-date"
          placeholder="YYYY-MM-DD"
          value={input}
          onChange={(e) => setInput(e.target.value)}
        />
      </label>{' '}
      <button type="submit" data-testid="preview-set">
        Set
      </button>{' '}
      <button type="button" data-testid="preview-clear" onClick={() => apply('')}>
        Clear
      </button>
    </form>
  );
}
