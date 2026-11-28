package ai.caramel.support.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The JSON auth endpoints (contracts/auth-api.openapi.yaml). The controller holds no account
 * rules: {@link AuthService} checks and stores, and {@link SessionSignIn} starts the session.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final SessionSignIn sessionSignIn;

    public AuthController(AuthService authService, SessionSignIn sessionSignIn) {
        this.authService = authService;
        this.sessionSignIn = sessionSignIn;
    }

    /** Creates an account and signs it in: {@code 201} with the new user. */
    @PostMapping("/register")
    public ResponseEntity<MeResponse> register(@RequestBody RegisterRequest body,
                                               HttpServletRequest request,
                                               HttpServletResponse response) {
        AuthenticatedUser user = authService.register(body.email(), body.password());
        sessionSignIn.signIn(user, request, response);
        return ResponseEntity.status(HttpStatus.CREATED).body(MeResponse.of(user));
    }

    /**
     * Signs a returning user in: {@code 200} with the user, a new session ID, and a new CSRF token.
     * A wrong password and an unknown email both get {@code 401 INVALID_CREDENTIALS}.
     */
    @PostMapping("/login")
    public MeResponse login(@RequestBody LoginRequest body,
                            HttpServletRequest request,
                            HttpServletResponse response) {
        AuthenticatedUser user = authService.login(body.email(), body.password());
        sessionSignIn.signIn(user, request, response);
        return MeResponse.of(user);
    }

    /** The signed-in user. A visitor never reaches this: the chain answers {@code 401}. */
    @GetMapping("/me")
    public MeResponse me(@AuthenticationPrincipal AuthenticatedUser user) {
        return MeResponse.of(user);
    }
}
