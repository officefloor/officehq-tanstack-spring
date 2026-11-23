import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { AMOUNT } from '../claims/claims';
import { templatesKey, useTemplates } from './templates';
import type { ClaimTemplate } from './templates';

type Fields = { name: string; amount: string; note: string };
const EMPTY: Fields = { name: '', amount: '', note: '' };

/** The sheet's claim templates and the form that saves one; saving a name again replaces it. A
 *  blank name, or an amount the claim form would refuse, is refused. */
function Templates({ sheetId, user }: { sheetId: string; user: string }) {
  const templates = useTemplates(sheetId).data ?? [];
  const [fields, setFields] = useState<Fields>(EMPTY);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const save = useMutation({
    mutationFn: (f: Fields) =>
      putJson<ClaimTemplate>(`/api/sheets/${encodeURIComponent(sheetId)}/templates`, {
        user, name: f.name.trim(), amount: f.amount.trim(), note: f.note }),
    onSuccess: async () => {
      setFields(EMPTY);
      await queryClient.invalidateQueries({ queryKey: templatesKey(sheetId) });
    },
    onError: () => setError('That template could not be saved.'),
  });

  const change = (f: Partial<Fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    setError('');
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    if (fields.name.trim() === '') {
      setError('Enter a name for the template.');
      return;
    }
    if (!AMOUNT.test(fields.amount.trim())) {
      setError('Enter an amount of 0 or more, with up to two decimals.');
      return;
    }
    once(() => save.mutateAsync(fields));
  };

  return (
    <section data-testid="templates-panel">
      <h2>Claim templates</h2>
      <ul>
        {templates.map((t) => (
          <li key={t.name} data-testid={`template-row-${t.name}`}>
            <span data-testid="template-name">{t.name}</span>{' '}
            <span data-testid="template-amount">{t.amount}</span>{' '}
            <span data-testid="template-note">{t.note}</span>
          </li>
        ))}
      </ul>
      <form onSubmit={submit}>
        <input aria-label="Template name" placeholder="Name" data-testid="template-form-name"
          value={fields.name} onChange={(e) => change({ name: e.target.value })} />{' '}
        <input aria-label="Template amount" placeholder="Amount" inputMode="decimal" data-testid="template-form-amount"
          value={fields.amount} onChange={(e) => change({ amount: e.target.value })} />{' '}
        <input aria-label="Template note" placeholder="Note" data-testid="template-form-note"
          value={fields.note} onChange={(e) => change({ note: e.target.value })} />{' '}
        <button type="submit" data-testid="template-form-submit" disabled={save.isPending}>
          Save template
        </button>
        {error && (
          <span role="alert" data-testid="template-form-error">
            {error}
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 9, Component: Templates });
