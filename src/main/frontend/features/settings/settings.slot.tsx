import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../query/submitOnce';
import { HomeMain } from '../../slots/defs/homeMain';
import { putJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { sheetInfoKey, useSheetInfo } from '../sheet/sheet';
import type { SheetInfo } from '../sheet/sheet';

// The sheet's settings: its clerk limit (two decimals; blank: no limit). A clerk can settle a claim
// only when its due is at or below the limit.

function Settings() {
  const [sheet] = useCurrentSheet();
  // a fresh form (nothing typed, no old error) for each sheet loaded
  return <SettingsPanel key={sheet} />;
}

function SettingsPanel() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const info = useSheetInfo();
  const queryClient = useQueryClient();
  const [clerkLimit, setClerkLimit] = useState('');

  const save = useMutation({
    mutationFn: (value: string) =>
      putJson<SheetInfo>(`/api/sheets/${encodeURIComponent(sheet)}/settings/clerk-limit`, { value, by: user }),
    onSuccess: async () => {
      setClerkLimit('');
      await queryClient.invalidateQueries({ queryKey: sheetInfoKey(sheet) });
    },
  });
  const submitSave = useSubmitOnce(save);

  if (!user || !sheet) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitSave(clerkLimit.trim());
  };

  return (
    <section data-testid="settings">
      <h2>Settings</h2>
      <form onSubmit={submit} data-testid="settings-form">
        <label>
          Clerk limit{' '}
          <input
            data-testid="setting-clerk-limit"
            placeholder="Amount (blank: no limit)"
            inputMode="decimal"
            value={clerkLimit}
            onChange={(e) => {
              setClerkLimit(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        now <span data-testid="setting-clerk-limit-current">{info.data?.clerkLimit ?? ''}</span>{' '}
        <button type="submit" data-testid="settings-save" disabled={save.isPending}>
          Save settings
        </button>
        {save.isError && (
          <span data-testid="settings-error">Enter a clerk limit of 0.00 or more (up to two decimals), or blank for no limit.</span>
        )}
      </form>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 7, Component: Settings });
