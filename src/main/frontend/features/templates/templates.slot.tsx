import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../query/submitOnce';
import { HomeMain } from '../../slots/defs/homeMain';
import { postJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { templatesKey, useTemplates } from './templates';
import type { TemplateRow } from './templates';
import { useFig } from '../locale/locale';

// Claim templates: a name, an amount and a note, saved from a form. Saving a name again replaces
// that template. A blank name, or an amount the claim form would refuse, is refused.

type Form = { name: string; amount: string; note: string };
const EMPTY: Form = { name: '', amount: '', note: '' };

function Templates() {
  const [sheet] = useCurrentSheet();
  // a fresh form (nothing typed, no old error) for each sheet loaded
  return <TemplatesPanel key={sheet} />;
}

function TemplatesPanel() {
  const fig = useFig();
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [form, setForm] = useState<Form>(EMPTY);
  const templates = useTemplates();

  const save = useMutation({
    mutationFn: (f: Form) =>
      postJson<TemplateRow>(`/api/sheets/${encodeURIComponent(sheet)}/templates`, {
        name: f.name.trim(),
        amount: f.amount.trim(),
        note: f.note.trim(),
        by: user,
      }),
    onSuccess: async () => {
      setForm(EMPTY);
      await queryClient.invalidateQueries({ queryKey: templatesKey(sheet) });
    },
  });
  const submitSave = useSubmitOnce(save);

  if (!user || !sheet) return null;

  const change = (patch: Partial<Form>) => {
    setForm((f) => ({ ...f, ...patch }));
    save.reset();
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitSave(form);
  };

  return (
    <section data-testid="templates">
      <h2>Claim templates</h2>
      <form onSubmit={submit} data-testid="template-form">
        <input data-testid="template-form-name" placeholder="Name" value={form.name} onChange={(e) => change({ name: e.target.value })} />
        <input
          data-testid="template-form-amount"
          placeholder="Amount"
          inputMode="decimal"
          value={form.amount}
          onChange={(e) => change({ amount: e.target.value })}
        />
        <input data-testid="template-form-note" placeholder="Note" value={form.note} onChange={(e) => change({ note: e.target.value })} />
        <button type="submit" data-testid="template-form-submit" disabled={save.isPending}>
          Save template
        </button>
        {save.isError && (
          <span data-testid="template-form-error">Enter a name and an amount (not negative, up to two decimals).</span>
        )}
      </form>
      <table data-testid="template-rows">
        <tbody>
          {(templates.data ?? []).map((t) => (
            <tr key={t.id} data-testid={`template-row-${t.name}`}>
              <td data-testid="template-name">{t.name}</td>
              <td data-testid="template-amount">{fig(t.amount)}</td>
              <td data-testid="template-note">{t.note}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 7.8, Component: Templates });
