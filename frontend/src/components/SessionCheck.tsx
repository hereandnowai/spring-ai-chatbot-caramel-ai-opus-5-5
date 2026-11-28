interface Props {
  /** Why the check could not be made, or `null` while it is running. */
  error: string | null;
  onRetry: () => void;
}

/**
 * What a visitor sees while the app asks the server who is signed in (FR-034, US3 scenario 4).
 * While the check runs, one status line is announced once; no form and no chat are shown, so
 * nothing flashes before the answer arrives. If the check cannot be made, it says so and offers a
 * retry.
 */
export function SessionCheck({ error, onRetry }: Props) {
  if (error === null) {
    return (
      <p className="bubble__note" role="status">
        Checking your session…
      </p>
    );
  }
  return (
    <div className="error-banner" role="alert">
      <p>{error}</p>
      <button type="button" onClick={onRetry}>
        Try again
      </button>
    </div>
  );
}
