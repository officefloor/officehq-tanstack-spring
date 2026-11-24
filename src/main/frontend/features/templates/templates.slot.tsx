import { Fig } from '../locale/locale';
import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { useSubmitOnce } from '../../api/once';
import { useCurrentUser } from '../session/session';
import { saveTemplate, templatesKey, useTemplates, type TemplateInput } from './templates';

const EMPTY: TemplateInput = { name: '', amount: '', note: '' };

// The sheet's claim templates: a form saving one (a name saved again replaces that template) and
// the list. A blank name or an amount the claim form would refuse is refused, with the error on the form.
function Templates({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const templates = useTemplates(sheetId).data ?? [];
  const [form, setForm] = useState<TemplateInput>(EMPTY);
  const submitOnce = useSubmitOnce();

  const save = useMutation({
    mutationFn: (t: TemplateInput) => saveTemplate(sheetId, t, user),
    onSuccess: async () => {
      setForm(EMPTY);
      await queryClient.invalidateQueries({ queryKey: templatesKey(sheetId) });
    },
  });

  const change = (patch: Partial<TemplateInput>) => {
    setForm((f) => ({ ...f, ...patch }));
    save.reset();
  };

  return (
    <section data-testid="templates">
      <h2>Claim templates</h2>
      <form
        data-testid="template-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            save.reset();
            return save.mutateAsync(form);
          });
        }}
      >
        <input data-testid="template-form-name" placeholder="Name" value={form.name} onChange={(e) => change({ name: e.target.value })} />{' '}
        <input
          data-testid="template-form-amount"
          placeholder="Amount"
          inputMode="decimal"
          value={form.amount}
          onChange={(e) => change({ amount: e.target.value })}
        />{' '}
        <input data-testid="template-form-note" placeholder="Note" value={form.note} onChange={(e) => change({ note: e.target.value })} />{' '}
        <button type="submit" data-testid="template-form-submit" disabled={save.isPending}>
          Save template
        </button>
        {save.isError && (
          <span data-testid="template-form-error" role="alert">
            A template needs a name and an amount of 0.00 or more with up to two decimals.
          </span>
        )}
      </form>
      <ul data-testid="template-list">
        {templates.map((t) => (
          <li key={t.id} data-testid={`template-row-${t.name}`}>
            <span data-testid="template-name">{t.name}</span>{' '}
            <span data-testid="template-amount"><Fig v={t.amount} /></span>{' '}
            <span data-testid="template-note">{t.note}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 9.5, Component: Templates });
