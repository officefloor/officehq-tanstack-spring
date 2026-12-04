import { useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError } from '../../api/http';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { AMOUNT } from '../claims/claimsQuery';
import { saveTemplate, templatesKey, useTemplates } from './templatesQuery';

// The sheet's claim templates: a form that saves one (a name, an amount and a note; saving a name
// again replaces it), and the list of them. Each person's row adds a claim from one.
function Templates() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const templates = useTemplates(sheetId, user, sheet.isSuccess);
  const queryClient = useQueryClient();
  const [name, setName] = useState('');
  const [amount, setAmount] = useState('');
  const [note, setNote] = useState('');
  const [error, setError] = useState('');

  const save = useSingleMutation({
    mutationFn: (input: { name: string; amount: string; note: string }) => saveTemplate(sheetId, input, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: templatesKey(sheetId) });
      setName('');
      setAmount('');
      setNote('');
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && (e.status === 400 || e.status === 422)
          ? 'A template needs a name and an amount of up to two decimals.'
          : 'The template could not be saved.',
      ),
  });

  if (!user || !sheet.data) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const n = name.trim();
    if (n === '') {
      setError('A template needs a name.');
      return;
    }
    const a = amount.trim();
    if (!AMOUNT.test(a)) {
      setError('An amount has up to two decimals (and is not negative).');
      return;
    }
    save.mutate({ name: n, amount: a, note });
  };

  const edited = (set: (v: string) => void) => (v: string) => {
    set(v);
    setError('');
  };

  return (
    <section data-testid="templates">
      <h2>Claim templates</h2>
      <form onSubmit={submit}>
        <input
          data-testid="template-form-name"
          aria-label="Template name"
          placeholder="Name"
          value={name}
          onChange={(e) => edited(setName)(e.target.value)}
        />{' '}
        <input
          data-testid="template-form-amount"
          aria-label="Template amount"
          placeholder="Amount"
          inputMode="decimal"
          value={amount}
          onChange={(e) => edited(setAmount)(e.target.value)}
        />{' '}
        <input
          data-testid="template-form-note"
          aria-label="Template note"
          placeholder="Note"
          value={note}
          onChange={(e) => edited(setNote)(e.target.value)}
        />{' '}
        <button type="submit" data-testid="template-form-submit" disabled={save.isPending}>
          Save template
        </button>
        {error && (
          <span data-testid="template-form-error" role="alert">
            {error}
          </span>
        )}
      </form>
      {templates.isError && <p role="alert">The templates could not be loaded.</p>}
      <ul>
        {(templates.data ?? []).map((t) => (
          <li key={t.id} data-testid={`template-row-${t.name}`}>
            <span data-testid="template-name">{t.name}</span>{' '}
            <span data-testid="template-amount">{t.amount}</span>{' '}
            <span data-testid="template-note">{t.note}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 7.7, Component: Templates });
