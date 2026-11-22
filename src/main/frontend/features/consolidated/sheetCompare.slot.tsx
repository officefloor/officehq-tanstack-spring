import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetPanels } from '../../slots/defs/sheetPanels';

/**
 * Compares this sheet with another: one line per grade, `<grade> <this sheet's> <the other's>`,
 * each the grade's summary due-total (0.00 where the other sheet has no one on the grade); a sheet
 * that does not exist gives no lines.
 */
function SheetCompare({ sheet }: { user: string; sheet: string }) {
  const [other, setOther] = useState('');
  const [error, setError] = useState('');
  const compare = useMutation({
    mutationFn: (o: string) =>
      getJson<string[]>(`/api/sheets/${encodeURIComponent(sheet)}/compare?${new URLSearchParams({ other: o })}`),
    onError: () => setError('Could not compare with that sheet.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    compare.reset();
    compare.mutate(other.trim());
  };

  return (
    <section>
      <h3>Compare with another sheet</h3>
      <form onSubmit={submit}>
        Sheet:{' '}
        <input
          data-testid="compare-sheet"
          value={other}
          onChange={(e) => {
            setOther(e.target.value);
            setError('');
          }}
        />{' '}
        <button type="submit" data-testid="compare">
          Compare
        </button>
      </form>
      {error && (
        <p role="alert" data-testid="compare-error">
          {error}
        </p>
      )}
      <ul>
        {(compare.data ?? []).map((line, i) => (
          <li key={i} data-testid="compare-line">
            {line}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 15.3, Component: SheetCompare });
