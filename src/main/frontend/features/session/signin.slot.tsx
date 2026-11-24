import { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/once';
import { HomeTop } from '../../slots/defs/homeTop';
import { useCurrentUser } from './session';
import { LocalePicker } from '../locale/LocalePicker';

// Sign in by typing a name; there is no password. The signed-in name then shows on the screen.
function SignIn() {
  const [user, setUser] = useCurrentUser();
  const [name, setName] = useState('');
  const signIn = useMutation({
    mutationFn: (n: string) => postJson<{ name: string }>('/api/session', { name: n }),
    onSuccess: (u) => {
      setUser(u.name);
      setName('');
    },
  });
  const submitOnce = useSubmitOnce();

  if (user) {
    return (
      <section data-testid="session">
        Signed in as <strong data-testid="current-user">{user}</strong>{' '}
        <button type="button" data-testid="signout" onClick={() => setUser(undefined)}>
          Sign out
        </button>{' '}
        <LocalePicker user={user} />
      </section>
    );
  }

  return (
    <form
      data-testid="signin-form"
      onSubmit={(e) => {
        e.preventDefault();
        submitOnce(() => signIn.mutateAsync(name));
      }}
    >
      <label>
        Name{' '}
        <input
          data-testid="signin-name"
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            signIn.reset();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="signin-submit" disabled={signIn.isPending}>
        Sign in
      </button>
      {signIn.isError && (
        <span data-testid="signin-error" role="alert">
          Type a name to sign in.
        </span>
      )}
    </form>
  );
}

export const contribution = HomeTop.fill({ order: 0, Component: SignIn });
