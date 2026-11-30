import { useState } from 'react';
import { LOCALES, type Locale, useLocale, useSetLocale } from './locale';

/** The signed-in user's locale: the one in force, and the select and button that change it. */
export function LocalePicker() {
  const current = useLocale();
  const save = useSetLocale();
  const [choice, setChoice] = useState<Locale | ''>('');
  return (
    <form
      data-testid="user-locale-form"
      onSubmit={(e) => {
        e.preventDefault();
        save.reset();
        save.mutate(choice === '' ? current : choice);
      }}
    >
      Locale <strong data-testid="user-locale-current">{current}</strong>{' '}
      <select
        data-testid="user-locale"
        value={choice === '' ? current : choice}
        onChange={(e) => {
          setChoice(e.target.value as Locale);
          save.reset();
        }}
      >
        {LOCALES.map((l) => (
          <option key={l} value={l}>
            {l}
          </option>
        ))}
      </select>{' '}
      <button type="submit" data-testid="user-locale-save" disabled={save.isPending}>
        Save
      </button>
      {save.isError && <p data-testid="user-locale-error">Could not change the locale.</p>}
    </form>
  );
}
