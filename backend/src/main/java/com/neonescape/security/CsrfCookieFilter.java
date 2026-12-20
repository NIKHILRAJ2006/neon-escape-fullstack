package com.neonescape.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Forces Spring Security to actually write the {@code XSRF-TOKEN} cookie
 * on responses. Spring only writes that cookie when the token is accessed,
 * and a pure REST API never renders a page that would access it - so this
 * filter touches the token on every request. The frontend then reads the
 * (non-HttpOnly) cookie and echoes it back in the {@code X-XSRF-TOKEN}
 * header on state-changing requests. That is the classic double-submit
 * CSRF defence, layered on top of the auth cookie's SameSite=Lax.
 */
@Component
public class CsrfCookieFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        CsrfToken csrfToken = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        if (csrfToken != null) {
            // Accessing the token value triggers writing the XSRF-TOKEN cookie.
            csrfToken.getToken();
        }
        filterChain.doFilter(request, response);
    }
}
