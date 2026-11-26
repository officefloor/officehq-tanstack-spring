import { useState } from 'react';
import { useNavigate } from '@tanstack/react-router';
import { useQueryClient } from '@tanstack/react-query';
import { PREVIEW_PARAM } from '../../api/preview';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { SheetBody } from '../../slots/defs/sheetBody';

/**
 * This screen's preview date: set, every figure on the sheet is shown as if the sheet's today were
 * that date, over the sheet's current records. Changes still use the sheet's real today. It is this
 * user's screen only: it lives in the URL, and the reads from this screen carry it.
 */
function Preview() {
  const [preview] = useSearchParam(PREVIEW_PARAM, asString);
  const [date, setDate] = useState('');
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const apply = async (value: string) => {
    await navigate({
      to: '.',
      search: (prev: Record<string, unknown>) => {
        const next = { ...prev };
        if (value) next[PREVIEW_PARAM] = value;
        else delete next[PREVIEW_PARAM];
        return next;
      },
      replace: true,
    });
    // Everything on screen is read again, as if today were the new date (or as it is).
    await queryClient.resetQueries();
  };

  return (
    <form
      data-testid="preview-form"
      onSubmit={(e) => {
        e.preventDefault();
        if (date.trim()) void apply(date.trim());
      }}
    >
      Preview: <strong data-testid="sheet-preview">{preview}</strong>{' '}
      <input type="date" data-testid="preview-date" value={date} onChange={(e) => setDate(e.target.value)} />{' '}
      <button type="submit" data-testid="preview-set">
        Preview as of
      </button>{' '}
      <button type="button" data-testid="preview-clear" onClick={() => void apply('')}>
        Clear preview
      </button>
    </form>
  );
}

export const contribution = SheetBody.fill({ order: 1.1, Component: Preview });
