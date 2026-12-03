import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { useSaveTemplate, useTemplates } from './useTemplates';
import { Fig } from '../locale/Fig';

/** The sheet's claim templates and the form that saves one. Each person's row adds a claim from one. */
function Templates({ sheetId }: { sheetId: string }) {
  const templates = useTemplates(sheetId).data ?? [];
  const save = useSaveTemplate(sheetId);
  const submitOnce = useSubmitOnce(save);
  const [name, setName] = useState('');
  const [amount, setAmount] = useState('');
  const [note, setNote] = useState('');

  const field = (set: (v: string) => void) => (e: { target: { value: string } }) => {
    set(e.target.value);
    save.reset();
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitOnce({ name, amount, note }, {
      onSuccess: () => {
        setName('');
        setAmount('');
        setNote('');
      },
    });
  };

  return (
    <section data-testid="templates">
      <h2>Claim templates</h2>
      <form data-testid="template-form" onSubmit={submit}>
        <input data-testid="template-form-name" placeholder="name" value={name} onChange={field(setName)} />{' '}
        <input data-testid="template-form-amount" placeholder="0.00" value={amount} onChange={field(setAmount)} />{' '}
        <input data-testid="template-form-note" placeholder="note" value={note} onChange={field(setNote)} />{' '}
        <button type="submit" data-testid="template-form-submit" disabled={save.isPending}>
          Save template
        </button>
        {save.isError && (
          <p role="alert" data-testid="template-form-error">
            Enter a name, and an amount with up to two decimals, 0.00 or more.
          </p>
        )}
      </form>
      <ul data-testid="template-list">
        {templates.map((t) => (
          <li key={t.name} data-testid={`template-row-${t.name}`}>
            <span data-testid="template-name">{t.name}</span>{' '}
            <span data-testid="template-amount"><Fig v={t.amount} /></span>{' '}
            <span data-testid="template-note">{t.note}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetView.fill({ order: 6.7, Component: Templates });
