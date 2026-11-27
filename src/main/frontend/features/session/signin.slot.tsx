import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation } from '@tanstack/react-query';
import { useSubmitOnce } from '../../query/submitOnce';
import { AppHeader } from '../../slots/defs/appHeader';
import { postJson } from '../../api/http';
import { useCurrentUser } from './session';

function SignIn() {
  const [user, setUser] = useCurrentUser();
  const [name, setName] = useState('');
  const signIn = useMutation({
    mutationFn: (n: string) => postJson<{ name: string }>('/api/session', { name: n }),
    onSuccess: (s) => setUser(s.name),
  });
  const submitSignIn = useSubmitOnce(signIn);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitSignIn(name);
  };

  return (
    <div data-testid="session">
      <form onSubmit={submit}>
        <input
          data-testid="signin-name"
          placeholder="Your name"
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            signIn.reset();
          }}
        />
        <button type="submit" data-testid="signin-submit" disabled={signIn.isPending}>
          Sign in
        </button>
        {signIn.isError && <span data-testid="signin-error">Enter a name to sign in.</span>}
      </form>
      {user && (
        <span>
          Signed in as <strong data-testid="current-user">{user}</strong>
        </span>
      )}
    </div>
  );
}

export const contribution = AppHeader.fill({ order: 0, Component: SignIn });
