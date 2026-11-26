import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { templatesKey, useTemplates, type TemplateView } from './useTemplates';

type Fields = { name: string; amount: string; note: string };
const EMPTY: Fields = { name: '', amount: '', note: '' };
// An amount the claim form takes for a claim that corrects nothing: at most two decimals, not negative.
const AMOUNT = /^\d+(\.\d{1,2})?$/;

// The sheet's claim templates and a form that saves one; saving a name again replaces that template.
// A blank name, or an amount the claim form would refuse, is refused, shown beside the form. Each
// person's row adds a draft claim from a template (features/claims).
function Templates({ sheetId, user }: { sheetId: string; user: string }) {
  const templates = useTemplates(sheetId);
  const [fields, setFields] = useState<Fields>(EMPTY);
  const queryClient = useQueryClient();

  const save = useSingleFlightMutation({
    mutationFn: (f: Fields) => {
      const body = { name: f.name.trim(), amount: f.amount.trim(), note: f.note, user };
      if (body.name === '') return Promise.reject(new Error('blank name'));
      if (!AMOUNT.test(body.amount)) return Promise.reject(new Error('invalid amount'));
      return postJson<TemplateView>(`/api/sheets/${encodeURIComponent(sheetId)}/templates`, body);
    },
    onSuccess: async () => {
      setFields(EMPTY);
      await queryClient.invalidateQueries({ queryKey: templatesKey(sheetId) });
    },
  });

  const change = (f: Partial<Fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    save.reset();
  };

  return (
    <section data-testid="templates-panel">
      <h2>Claim templates</h2>
      <table>
        <thead>
          <tr>
            <th>Name</th>
            <th>Amount</th>
            <th>Note</th>
          </tr>
        </thead>
        <tbody>
          {(templates.data ?? []).map((t) => (
            <tr key={t.id} data-testid={`template-row-${t.name}`}>
              <td data-testid="template-name">{t.name}</td>
              <td data-testid="template-amount">{t.amount}</td>
              <td data-testid="template-note">{t.note}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          save.reset();
          save.mutate(fields);
        }}
      >
        <input
          data-testid="template-form-name"
          aria-label="Template name"
          placeholder="Name"
          value={fields.name}
          onChange={(e) => change({ name: e.target.value })}
        />{' '}
        <input
          data-testid="template-form-amount"
          aria-label="Template amount"
          placeholder="Amount"
          inputMode="decimal"
          value={fields.amount}
          onChange={(e) => change({ amount: e.target.value })}
        />{' '}
        <input
          data-testid="template-form-note"
          aria-label="Template note"
          placeholder="Note"
          value={fields.note}
          onChange={(e) => change({ note: e.target.value })}
        />{' '}
        <button type="submit" data-testid="template-form-submit" disabled={save.isPending}>
          Save template
        </button>
        {save.isError && (
          <span role="alert" data-testid="template-form-error">
            {' '}A template needs a name and an amount (not negative) with at most two decimals.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 7.7, Component: Templates });
