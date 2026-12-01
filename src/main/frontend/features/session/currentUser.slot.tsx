import { AppNav } from '../../slots/defs/appNav';
import { useSession } from './useSession';

// The signed-in name, shown in the nav bar.
function CurrentUserBadge() {
  const { data } = useSession();
  if (!data?.user) return null;
  return (
    <span>
      {' '}Signed in as <strong data-testid="current-user">{data.user}</strong>
    </span>
  );
}

export const contribution = AppNav.fill({ order: 100, Component: CurrentUserBadge });
