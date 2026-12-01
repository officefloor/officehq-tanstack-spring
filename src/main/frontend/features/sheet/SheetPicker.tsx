import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { useActiveSheet, useLoadSheet } from './useSheet';

/** Type a sheet id and load it; the active sheet id shows beside it. */
export function SheetPicker() {
  const [active] = useActiveSheet();
  const [id, setId] = useState('');
  const load = useLoadSheet();
  const submitOnce = useSubmitOnce(load);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitOnce(id.trim());
  };

  return (
    <form data-testid="sheet-picker" onSubmit={submit}>
      <label>
        Sheet{' '}
        <input
          data-testid="sheet-id-input"
          value={id}
          onChange={(e) => {
            setId(e.target.value);
            load.reset();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="sheet-load" disabled={load.isPending}>
        Load
      </button>{' '}
      <span>
        Active sheet: <strong data-testid="sheet-current-id">{active}</strong>
      </span>
      {load.isError && (
        <p role="alert" data-testid="sheet-load-error">
          Enter a sheet id to load.
        </p>
      )}
    </form>
  );
}
