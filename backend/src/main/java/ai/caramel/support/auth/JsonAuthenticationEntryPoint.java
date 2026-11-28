package ai.caramel.support.auth;

import ai.caramel.support.web.ApiError;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import tools.jackson.databind.ObjectMapper;

/**
 * Answers an unauthenticated request with a JSON {@code 401 UNAUTHENTICATED} (research A-13,
 * Constitution VI). It never redirects and sets no {@code WWW-Authenticate} header, so the browser
 * never shows its own login prompt.
 *
 * <p>Not a {@code @Component}: {@code SecurityConfig} builds it, so it is used only by the chain.
 */
public class JsonAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper;

    public JsonAuthenticationEntryPoint(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        write(response, AuthErrorCode.UNAUTHENTICATED, objectMapper);
    }

    static void write(HttpServletResponse response, AuthErrorCode code, ObjectMapper objectMapper)
            throws IOException {
        response.setStatus(code.status());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(objectMapper.writeValueAsString(ApiError.of(code)));
    }
}
