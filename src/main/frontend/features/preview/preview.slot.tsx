import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useNavigate } from '@tanstack/react-router';
import { HomeTop } from '../../slots/defs/homeTop';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { useCurrentUser } from '../session/session';

// The preview date: while it is set, every figure on this user's screen is worked out as if the
// sheet's today were that date (overdue, late charges, holds, deferrals, retirements, the grade and
// rate in force), over the sheet's current records. Every change is still made on the sheet's real
// today, and nothing a change of today does happens. It lives in the URL (`preview`), so it belongs
// to this screen only; every read carries it (api/http.ts) and the sheet's today on screen is
// replaced by it for figures (features/sheet useSheetToday).
function Preview() {
  const [user] = useCurrentUser();
  const [preview] = useSearchParam('preview', asString);
  const [input, setInput] = useState('');
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const show = async (date: string) => {
    await navigate({
      to: '.',
      search: (prev: Record<string, unknown>) => {
        const next = { ...prev };
        if (date === '') delete next.preview;
        else next.preview = date;
        return next;
      },
      replace: true,
    });
    // Everything on screen is re-read at the new date (or at the sheet's today).
    await queryClient.invalidateQueries();
  };

  if (!user) return <></>;

  return (
    <section data-testid="preview">
      <form
        onSubmit={(e) => {
          e.preventDefault();
          const date = input.trim();
          if (/^\d{4}-\d{2}-\d{2}$/.test(date)) void show(date);
        }}
      >
        <label>
          Preview at{' '}
          <input data-testid="preview-date" type="date" value={input} onChange={(e) => setInput(e.target.value)} />
        </label>{' '}
        <button type="submit" data-testid="preview-set">
          Preview
        </button>{' '}
        <button type="button" data-testid="preview-clear" onClick={() => void show('')}>
          Clear preview
        </button>{' '}
        Previewing: <strong data-testid="sheet-preview">{preview}</strong>
      </form>
    </section>
  );
}

export const contribution = HomeTop.fill({ order: 16, Component: Preview });
