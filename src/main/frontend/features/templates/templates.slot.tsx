import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { AMOUNT } from '../claims/claims';
import { templatesKey, templatesPath, useTemplates } from './templates';
import type { ClaimTemplate } from './templates';

/** The sheet's claim templates and a form to save one; saving a name again replaces that template. */
function Templates({ user, sheet }: { user: string; sheet: string }) {
  const templates = useTemplates(sheet);
  const queryClient = useQueryClient();
  const [name, setName] = useState('');
  const [amount, setAmount] = useState('');
  const [note, setNote] = useState('');
  const [error, setError] = useState('');

  const once = useSubmitOnce();
  const save = useMutation({
    onSettled: once.release,
    mutationFn: (body: { name: string; amount: string; note: string }) =>
      postJson<ClaimTemplate[]>(templatesPath(sheet), { user, ...body }),
    onSuccess: (saved) => {
      queryClient.setQueryData(templatesKey(sheet), saved);
      setName('');
      setAmount('');
      setNote('');
    },
    onError: () => setError('That template could not be saved.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const n = name.trim();
    const a = amount.trim();
    if (n === '') {
      setError('Type a name for the template.');
      return;
    }
    if (!AMOUNT.test(a)) {
      setError('Type an amount of 0 or more with up to two decimals.');
      return;
    }
    if (!once.take()) return;
    save.mutate({ name: n, amount: a, note });
  };

  const field = (set: (v: string) => void) => (e: { target: { value: string } }) => {
    set(e.target.value);
    setError('');
  };

  return (
    <section data-testid="templates-panel">
      <h2>Claim templates</h2>
      <table>
        <tbody>
          {(templates.data ?? []).map((t) => (
            <tr key={t.name} data-testid={`template-row-${t.name}`}>
              <td data-testid="template-name">{t.name}</td>
              <td data-testid="template-amount">{t.amount}</td>
              <td data-testid="template-note">{t.note}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <form onSubmit={submit}>
        <input data-testid="template-form-name" placeholder="Name" value={name} onChange={field(setName)} />{' '}
        <input data-testid="template-form-amount" placeholder="Amount" value={amount} onChange={field(setAmount)} />{' '}
        <input data-testid="template-form-note" placeholder="Note" value={note} onChange={field(setNote)} />{' '}
        <button type="submit" data-testid="template-form-submit" disabled={save.isPending}>
          Save template
        </button>
        {error && (
          <p role="alert" data-testid="template-form-error">
            {error}
          </p>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 6.6, Component: Templates });
