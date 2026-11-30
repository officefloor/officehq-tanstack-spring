import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { AMOUNT } from '../claims/claims';
import { useClaimTemplates, useSaveClaimTemplate } from './templates';
import { Fig } from '../locale/Fig';

/** The sheet's claim templates and the form to save one (saving a name again replaces it). */
function ClaimTemplates({ sheet }: { sheet: string }) {
  const templates = useClaimTemplates(sheet);
  const save = useSaveClaimTemplate(sheet);
  const [name, setName] = useState('');
  const [amount, setAmount] = useState('');
  const [note, setNote] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    save.reset();
  };
  return (
    <section data-testid="claim-templates">
      <h2>Claim templates</h2>
      <form
        data-testid="template-form"
        onSubmit={(e) => {
          e.preventDefault();
          changed();
          const f = { name: name.trim(), amount: amount.trim(), note };
          if (f.name === '' || !AMOUNT.test(f.amount)) {
            setInvalid(true);
            return;
          }
          save.mutate(f, {
            onSuccess: () => {
              setName('');
              setAmount('');
              setNote('');
            },
          });
        }}
      >
        <input
          data-testid="template-form-name"
          placeholder="Name"
          size={12}
          maxLength={200}
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            changed();
          }}
        />{' '}
        <input
          data-testid="template-form-amount"
          placeholder="Amount"
          size={8}
          value={amount}
          onChange={(e) => {
            setAmount(e.target.value);
            changed();
          }}
        />{' '}
        <input
          data-testid="template-form-note"
          placeholder="Note"
          maxLength={1000}
          value={note}
          onChange={(e) => {
            setNote(e.target.value);
            changed();
          }}
        />{' '}
        <button type="submit" data-testid="template-form-submit" disabled={save.isPending}>
          Save template
        </button>
        {(invalid || save.isError) && (
          <p data-testid="template-form-error">
            {invalid
              ? 'A template needs a name and an amount of 0.00 or more with up to two decimals.'
              : 'Could not save the template.'}
          </p>
        )}
      </form>
      {templates.isError && <p data-testid="claim-templates-error">Could not load the claim templates.</p>}
      <table data-testid="claim-templates-list">
        <tbody>
          {(templates.data ?? []).map((t) => (
            <tr key={t.name} data-testid={`template-row-${t.name}`}>
              <td data-testid="template-name">{t.name}</td>
              <td data-testid="template-amount"><Fig>{t.amount}</Fig></td>
              <td data-testid="template-note">{t.note}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 5.7, Component: ClaimTemplates });
