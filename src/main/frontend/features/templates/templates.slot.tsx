import { useFigure } from '../locale/useLocale';
import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import type { ClaimTemplate } from './useTemplates';
import { templatesKey, useTemplates } from './useTemplates';

/**
 * The sheet's claim templates (one row each) and the form that saves one. Saving a name again
 * replaces that template; claims already made from it keep what they were made with. A blank name,
 * an amount the claim form would refuse (missing, more than two decimals, negative) or a user who
 * may not edit is refused with the form's error, which goes as soon as the form is changed or
 * submitted again.
 */
function Templates({ sheetId, user }: { sheetId: string; user: string }) {
  const fig = useFigure();
  const list = useTemplates(sheetId);
  const [name, setName] = useState('');
  const [amount, setAmount] = useState('');
  const [note, setNote] = useState('');
  const queryClient = useQueryClient();
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: { name: string; amount: string; note: string; user: string }) =>
      putJson<ClaimTemplate>(`/api/sheets/${encodeURIComponent(sheetId)}/templates`, body),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: templatesKey(sheetId) });
      setName('');
      setAmount('');
      setNote('');
    },
  });
  const field = (set: (v: string) => void) => (e: React.ChangeEvent<HTMLInputElement>) => {
    set(e.target.value);
    save.reset();
  };

  return (
    <section>
      <h2>Claim templates</h2>
      <table>
        <tbody>
          {(list.data ?? []).map((t) => (
            <tr key={t.id} data-testid={`template-row-${t.name}`}>
              <td data-testid="template-name">{t.name}</td>
              <td data-testid="template-amount">{fig(t.amount)}</td>
              <td data-testid="template-note">{t.note}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          submit({ name: name.trim(), amount: amount.trim(), note, user });
        }}
      >
        <input data-testid="template-form-name" aria-label="Template name" placeholder="Name" value={name} onChange={field(setName)} />{' '}
        <input data-testid="template-form-amount" aria-label="Template amount" placeholder="Amount" inputMode="decimal" value={amount} onChange={field(setAmount)} />{' '}
        <input data-testid="template-form-note" aria-label="Template note" placeholder="Note" value={note} onChange={field(setNote)} />{' '}
        <button type="submit" data-testid="template-form-submit" disabled={save.isPending}>
          Save template
        </button>
        {save.isError && (
          <span role="alert" data-testid="template-form-error">
            {' '}
            The template could not be saved: it needs a name, and an amount with at most two decimals that is not negative.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 9.5, Component: Templates });
