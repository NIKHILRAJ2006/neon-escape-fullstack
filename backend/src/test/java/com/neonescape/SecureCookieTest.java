package com.neonescape;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies the Secure cookie flag behaviour: with
 * {@code app.cookie.secure=true} (COOKIE_SECURE=true, for HTTPS
 * deployments) the JWT cookie must carry the Secure attribute.
 * The default (plain-HTTP local dev) case is covered in
 * {@link NeonEscapeApiTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.cookie.secure=true")
class SecureCookieTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void authCookieCarriesSecureAttributeWhenConfigured() throws Exception {
        Cookie csrf = mockMvc.perform(get("/api/leaderboard"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getCookie("XSRF-TOKEN");
        assertThat(csrf).isNotNull();

        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"secure_runner","email":"secure@example.com","password":"password123"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();

        String setCookie = result.getResponse().getHeaders("Set-Cookie").stream()
                .filter(h -> h.startsWith("neon_escape_token="))
                .findFirst().orElseThrow();
        assertThat(setCookie).contains("Secure");
        assertThat(setCookie).contains("HttpOnly");
        assertThat(setCookie).contains("SameSite=Lax");
        assertThat(setCookie).contains("Path=/");
    }
}
