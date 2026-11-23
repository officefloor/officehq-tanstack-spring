import { useState } from 'react';
import type { FormEvent } from 'react';
import { useCurrentUser } from './session';

/** Sign in by typing a name; there is no password. */
export function SignIn() {
  const [, setUser] = useCurrentUser();
  const [name, setName] = useState('');
  const [error, setError] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const trimmed = name.trim();
    if (trimmed === '') {
      setError('Enter your name to sign in.');
      return;
    }
    setError('');
    setUser(trimmed);
  };

  return (
    <form data-testid="signin-form" onSubmit={submit}>
      <label>
        Your name{' '}
        <input
          data-testid="signin-name"
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            setError('');
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="signin-submit">
        Sign in
      </button>
      {error && (
        <p role="alert" data-testid="signin-error">
          {error}
        </p>
      )}
    </form>
  );
}
