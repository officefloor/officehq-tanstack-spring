import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

export type Session = { user: string | null };

/** Who is signed in on this browser (held by the server's session). Shared under ['session']. */
export function useSession() {
  return useQuery({ queryKey: ['session'], queryFn: () => getJson<Session>('/api/session') });
}

/** Sign in by name; no password. */
export function useSignIn() {
  return useMutation({
    mutationFn: (name: string) => postJson<Session>('/api/session', { name }),
    onSuccess: (session) => {
      queryClient.setQueryData(['session'], session);
      // whatever was read as the previous user is re-read as this one
      void queryClient.invalidateQueries({ predicate: (q) => q.queryKey[0] !== 'session' });
    },
  });
}
