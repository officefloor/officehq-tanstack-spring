import { useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { AppHeader } from '../../slots/defs/appHeader';
import { useCurrentUser, useSheetId } from '../session/session';
import { sheetKey, useSheet } from './sheetQuery';

// Sheet picker: type a sheet id and load it. Loading an id again re-reads it from the store.
function SheetPicker() {
  const [user] = useCurrentUser();
  const [sheetId, setSheetId] = useSheetId();
  const queryClient = useQueryClient();
  const [input, setInput] = useState('');
  const [formError, setFormError] = useState('');
  const sheet = useSheet(sheetId, user);

  if (!user) return null;

  const load = (e: FormEvent) => {
    e.preventDefault();
    const id = input.trim();
    if (!/^[A-Za-z0-9._-]{1,100}$/.test(id)) {
      setFormError('A sheet id is letters, digits, dots, dashes or underscores.');
      return;
    }
    setFormError('');
    // Drop whatever was cached for this id so the screen shows what the store holds now.
    void queryClient.resetQueries({ queryKey: sheetKey(id) });
    setSheetId(id);
  };

  const error = formError || (sheet.isError ? 'The sheet could not be loaded.' : '');

  return (
    <form onSubmit={load}>
      <label>
        Sheet{' '}
        <input
          data-testid="sheet-id-input"
          value={input}
          onChange={(e) => {
            setInput(e.target.value);
            setFormError('');
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="sheet-load">
        Load
      </button>{' '}
      {sheet.data && (
        <span>
          Active sheet: <strong data-testid="sheet-current-id">{sheet.data.id}</strong>
        </span>
      )}
      {error && <span data-testid="sheet-error" role="alert">{error}</span>}
    </form>
  );
}

export const contribution = AppHeader.fill({ order: 10, Component: SheetPicker });
