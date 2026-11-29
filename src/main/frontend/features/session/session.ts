import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

export type Session = { user: string | null; locale?: string; hiddenColumns?: string[] };

export const sessionKey = ['session'] as const;

/** Who is signed in (held server-side in this browser's session). */
export function useSession() {
  return useQuery({ queryKey: sessionKey, queryFn: () => getJson<Session>('/api/session') });
}
