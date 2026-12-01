import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { useSaveSettings, useSettings } from './useAccess';

/** The sheet's settings: the clerk limit in force, and the form that changes it (blank: no limit). */
function SheetSettings({ sheetId }: { sheetId: string }) {
  const current = useSettings(sheetId).data;
  const save = useSaveSettings(sheetId);
  const submitOnce = useSubmitOnce(save);
  const [clerkLimit, setClerkLimit] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitOnce({ clerkLimit });
  };

  return (
    <section data-testid="settings">
      <h2>Settings</h2>
      <form data-testid="settings-form" onSubmit={submit}>
        <label>
          Clerk limit{' '}
          <input
            data-testid="setting-clerk-limit"
            placeholder="0.00 (blank: no limit)"
            value={clerkLimit}
            onChange={(e) => {
              setClerkLimit(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        now <span data-testid="setting-clerk-limit-current">{current?.clerkLimit ?? ''}</span>{' '}
        <button type="submit" data-testid="settings-save" disabled={save.isPending}>
          Save settings
        </button>
        {save.isError && (
          <p role="alert" data-testid="settings-error">
            Enter a clerk limit of 0.00 or more with up to two decimals, or leave it blank for no limit.
          </p>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetView.fill({ order: 8, Component: SheetSettings });
