import { useAuth } from '../auth/AuthProvider';

/**
 * The signed-in email and the "Sign out" button, shown in the chat header beside "New chat"
 * (FR-033). Sign-out ends the session on the server and returns to the sign-in screen.
 */
export function AccountHeader() {
  const { user, signOut } = useAuth();

  return (
    <>
      {user && <span className="bubble__note account-header__email">{user.email}</span>}
      <button type="button" className="new-chat" onClick={() => void signOut()}>
        Sign out
      </button>
    </>
  );
}
