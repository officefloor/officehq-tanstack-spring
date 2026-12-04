import { useState } from 'react';
import type { FormEvent } from 'react';
import { AppHeader } from '../../slots/defs/appHeader';
import { useCurrentUser } from './session';

// Sign-in: type a name (no password). Once signed in, the name shows in the header.
function SignIn() {
  const [user, setUser] = useCurrentUser();
  const [name, setName] = useState('');
  const [error, setError] = useState('');

  if (user) {
    return (
      <div>
        Signed in as <strong data-testid="current-user">{user}</strong>{' '}
        <button type="button" data-testid="signout" onClick={() => setUser(undefined)}>
          Sign out
        </button>
      </div>
    );
  }

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const trimmed = name.trim();
    if (!trimmed) {
      setError('Type a name to sign in.');
      return;
    }
    setError('');
    setUser(trimmed);
  };

  return (
    <form onSubmit={submit}>
      <label>
        Name{' '}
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
      {error && <span data-testid="signin-error" role="alert">{error}</span>}
    </form>
  );
}

export const contribution = AppHeader.fill({ order: 0, Component: SignIn });
