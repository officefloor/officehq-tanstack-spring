import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { settingsKey, useSettings } from './useSettings';
import type { Settings } from './useSettings';

/**
 * The sheet's settings: the clerk limit in force (blank: no limit) and the form that saves it.
 * A clerk settles only a claim whose due is at or below the limit; a steward settles anything.
 * A limit below 0.00 or with more than two decimals is refused (400).
 */
function SheetSettings({ sheetId, user }: { sheetId: string; user: string }) {
  const settings = useSettings(sheetId);
  const [clerkLimit, setClerkLimit] = useState('');
  const queryClient = useQueryClient();
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: { clerkLimit: string | null; user: string }) =>
      putJson<Settings>(`/api/sheets/${encodeURIComponent(sheetId)}/settings`, body),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: settingsKey(sheetId) });
      setClerkLimit('');
    },
  });

  return (
    <section data-testid="settings">
      <h2>Settings</h2>
      <form
        data-testid="settings-form"
        onSubmit={(e) => {
          e.preventDefault();
          submit({ clerkLimit: clerkLimit.trim() || null, user });
        }}
      >
        Clerk limit: <strong data-testid="setting-clerk-limit-current">{settings.data?.clerkLimit ?? ''}</strong>{' '}
        <input
          data-testid="setting-clerk-limit"
          placeholder="No limit"
          inputMode="decimal"
          value={clerkLimit}
          onChange={(e) => {
            setClerkLimit(e.target.value);
            save.reset();
          }}
        />{' '}
        <button type="submit" data-testid="settings-save" disabled={save.isPending}>
          Save settings
        </button>
        {save.isError && (
          <p role="alert" data-testid="settings-error">
            The clerk limit is blank (no limit) or an amount of 0.00 or more, with at most two decimals.
          </p>
        )}
      </form>
      {settings.isError && <p role="alert" data-testid="settings-read-error">The settings could not be read.</p>}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 6, Component: SheetSettings });
