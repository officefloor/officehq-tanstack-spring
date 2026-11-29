import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { AMOUNT } from './claims';
import { templatesKey, useTemplates, type Template } from './templates';
import { useFigures } from '../locale/locale';

type Fields = { name: string; amount: string; note: string };
const EMPTY: Fields = { name: '', amount: '', note: '' };

// The sheet's claim templates and the form that saves one: a blank name, or an amount the claim form would refuse
// (it must be 0.00 or more with up to two decimals), is refused; saving a name again replaces that template.
function Templates({ sheet }: { sheet: string }) {
  const fig = useFigures();
  const qc = useQueryClient();
  const templates = useTemplates(sheet);
  const [fields, setFields] = useState<Fields>(EMPTY);
  const submitOnce = useSubmitOnce();
  const save = useMutation({
    mutationFn: (body: Fields) => {
      if (body.name.trim() === '') return Promise.reject(new Error('name'));
      if (!AMOUNT.test(body.amount.trim())) return Promise.reject(new Error('amount'));
      return postJson<Template>(`/api/sheets/${encodeURIComponent(sheet)}/templates`, body);
    },
    onSuccess: async () => {
      setFields(EMPTY);
      await qc.invalidateQueries({ queryKey: templatesKey(sheet) });
    },
  });

  const set = (key: keyof Fields) => (e: React.ChangeEvent<HTMLInputElement>) => {
    setFields((f) => ({ ...f, [key]: e.target.value }));
    save.reset();
  };

  return (
    <section data-testid="templates">
      <h2>Claim templates</h2>
      <ul data-testid="template-list">
        {(templates.data ?? []).map((t) => (
          <li key={t.name} data-testid={`template-row-${t.name}`}>
            <span data-testid="template-name">{t.name}</span>{' '}
            <span data-testid="template-amount">{fig(t.amount)}</span>{' '}
            <span data-testid="template-note">{t.note}</span>
          </li>
        ))}
      </ul>
      <form
        data-testid="template-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            save.reset();
            return save.mutateAsync(fields);
          });
        }}
      >
        <input data-testid="template-form-name" placeholder="Template name" value={fields.name} onChange={set('name')} />{' '}
        <input data-testid="template-form-amount" placeholder="Amount" value={fields.amount} onChange={set('amount')} />{' '}
        <input data-testid="template-form-note" placeholder="Note" value={fields.note} onChange={set('note')} />{' '}
        <button type="submit" data-testid="template-form-submit" disabled={save.isPending}>
          Save template
        </button>
        {save.isError && (
          <span data-testid="template-form-error" role="alert">
            {' '}Enter a name, and an amount of 0.00 or more with up to two decimals.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = HomePage.fill({ order: 6.6, Component: Templates });
