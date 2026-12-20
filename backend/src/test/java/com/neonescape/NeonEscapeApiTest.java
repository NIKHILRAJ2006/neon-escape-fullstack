package com.neonescape;

import com.neonescape.repository.GameScoreRepository;
import com.neonescape.repository.PlayerRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full API integration tests against an H2 database (test profile).
 * These prove the API behaviour; MySQL compatibility is verified
 * separately against a real MySQL/MariaDB instance - H2 passing is
 * not treated as proof of that.
 *
 * <p>Requests go through the real security filter chain, including the
 * CSRF double-submit flow the browser uses: first GET something to
 * receive the XSRF-TOKEN cookie, then echo it in the X-XSRF-TOKEN
 * header on POSTs.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NeonEscapeApiTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private PlayerRepository playerRepository;
    @Autowired
    private GameScoreRepository gameScoreRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanDatabase() {
        gameScoreRepository.deleteAll();
        playerRepository.deleteAll();
    }

    /* ------------------------- helpers ------------------------- */

    /** Fetches a fresh XSRF-TOKEN cookie exactly like the browser does. */
    private Cookie csrfCookie() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/leaderboard"))
                .andExpect(status().isOk())
                .andReturn();
        Cookie cookie = result.getResponse().getCookie("XSRF-TOKEN");
        assertThat(cookie).as("backend must issue an XSRF-TOKEN cookie").isNotNull();
        return cookie;
    }

    private MvcResult register(String username, String email, String password) throws Exception {
        Cookie csrf = csrfCookie();
        return mockMvc.perform(post("/api/auth/register")
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"%s","email":"%s","password":"%s"}
                                """.formatted(username, email, password)))
                .andReturn();
    }

    /** Registers a player, asserts success, and returns the auth cookie. */
    private Cookie registerAndGetAuthCookie(String username) throws Exception {
        MvcResult result = register(username, username + "@example.com", "password123");
        assertThat(result.getResponse().getStatus()).isEqualTo(201);
        Cookie auth = result.getResponse().getCookie("neon_escape_token");
        assertThat(auth).isNotNull();
        return auth;
    }

    private void submitScore(Cookie auth, int score, int level, int crystals) throws Exception {
        Cookie csrf = csrfCookie();
        mockMvc.perform(post("/api/scores")
                        .cookie(auth, csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"score":%d,"highestLevelCompleted":%d,"crystalsCollected":%d}
                                """.formatted(score, level, crystals)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.score").value(score));
    }

    private String setCookieHeader(MvcResult result, String cookieName) {
        List<String> headers = result.getResponse().getHeaders("Set-Cookie");
        return headers.stream()
                .filter(h -> h.startsWith(cookieName + "="))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No Set-Cookie for " + cookieName + " in " + headers));
    }

    /* --------------------- registration / login --------------------- */

    @Test
    void registerSucceedsSetsSecureHttpOnlyCookieAndMeWorks() throws Exception {
        MvcResult result = register("neon_runner", "runner@example.com", "password123");

        assertThat(result.getResponse().getStatus()).isEqualTo(201);
        String body = result.getResponse().getContentAsString();
        assertThat(body).contains("\"username\":\"neon_runner\"");
        assertThat(body).doesNotContain("password");

        // JWT cookie attributes: HttpOnly + SameSite=Lax + Path=/.
        // Secure is off in the test profile (plain HTTP); the
        // SecureCookieTest verifies it turns on when configured.
        String setCookie = setCookieHeader(result, "neon_escape_token");
        assertThat(setCookie).contains("HttpOnly");
        assertThat(setCookie).contains("SameSite=Lax");
        assertThat(setCookie).contains("Path=/");
        assertThat(setCookie).doesNotContain("Secure");

        Cookie auth = result.getResponse().getCookie("neon_escape_token");
        mockMvc.perform(get("/api/auth/me").cookie(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("neon_runner"))
                .andExpect(jsonPath("$.email").value("runner@example.com"));
    }

    @Test
    void passwordIsStoredAsBcryptHashNeverPlainText() throws Exception {
        registerAndGetAuthCookie("hash_check");
        String stored = playerRepository.findByUsername("hash_check").orElseThrow().getPasswordHash();
        assertThat(stored).startsWith("$2"); // BCrypt hash prefix
        assertThat(stored).doesNotContain("password123");
    }

    @Test
    void duplicateUsernameAndEmailAreRejectedWith409() throws Exception {
        registerAndGetAuthCookie("taken_name");

        MvcResult duplicateUsername = register("taken_name", "other@example.com", "password123");
        assertThat(duplicateUsername.getResponse().getStatus()).isEqualTo(409);
        assertThat(duplicateUsername.getResponse().getContentAsString()).contains("username");

        MvcResult duplicateEmail = register("another_name", "taken_name@example.com", "password123");
        assertThat(duplicateEmail.getResponse().getStatus()).isEqualTo(409);
        assertThat(duplicateEmail.getResponse().getContentAsString()).contains("email");
    }

    @Test
    void registrationValidationRejectsBadInput() throws Exception {
        Cookie csrf = csrfCookie();
        mockMvc.perform(post("/api/auth/register")
                        .cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"x!","email":"not-an-email","password":"short"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.username").exists())
                .andExpect(jsonPath("$.fieldErrors.email").exists())
                .andExpect(jsonPath("$.fieldErrors.password").exists());
    }

    @Test
    void loginSucceedsAndBadCredentialsFailGenerically() throws Exception {
        registerAndGetAuthCookie("login_user");

        Cookie csrf = csrfCookie();
        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"login_user","password":"password123"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("login_user"))
                .andReturn();
        assertThat(setCookieHeader(login, "neon_escape_token")).contains("HttpOnly");

        // Wrong password and unknown user: same generic 401 message.
        for (String attempt : List.of(
                "{\"username\":\"login_user\",\"password\":\"wrong-password\"}",
                "{\"username\":\"no_such_user\",\"password\":\"password123\"}")) {
            Cookie token = csrfCookie();
            mockMvc.perform(post("/api/auth/login")
                            .cookie(token).header("X-XSRF-TOKEN", token.getValue())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(attempt))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("Invalid username or password."));
        }
    }

    @Test
    void meFailsWithoutCookieAndWithTamperedToken() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());

        Cookie auth = registerAndGetAuthCookie("tamper_check");
        String tampered = auth.getValue().substring(0, auth.getValue().length() - 2) + "xx";
        mockMvc.perform(get("/api/auth/me").cookie(new Cookie("neon_escape_token", tampered)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/auth/me").cookie(new Cookie("neon_escape_token", "not-a-jwt")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutExpiresTheAuthCookie() throws Exception {
        Cookie auth = registerAndGetAuthCookie("logout_user");
        Cookie csrf = csrfCookie();

        MvcResult logout = mockMvc.perform(post("/api/auth/logout")
                        .cookie(auth, csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isNoContent())
                .andReturn();

        String setCookie = setCookieHeader(logout, "neon_escape_token");
        assertThat(setCookie).contains("Max-Age=0");
        assertThat(setCookie).contains("HttpOnly");

        // Browser now has no cookie -> /me is 401 again.
        mockMvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    /* --------------------------- CSRF / CORS --------------------------- */

    @Test
    void stateChangingRequestsWithoutCsrfTokenAreBlocked() throws Exception {
        // Login POST with no CSRF cookie/header at all.
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"anyone","password":"password123"}
                                """))
                .andExpect(status().isForbidden());

        // Authenticated score POST with the auth cookie but no CSRF token.
        Cookie auth = registerAndGetAuthCookie("csrf_user");
        mockMvc.perform(post("/api/scores")
                        .cookie(auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"score":100,"highestLevelCompleted":1,"crystalsCollected":1}
                                """))
                .andExpect(status().isForbidden());

        // Wrong CSRF token value is also blocked.
        Cookie csrf = csrfCookie();
        mockMvc.perform(post("/api/scores")
                        .cookie(auth, csrf)
                        .header("X-XSRF-TOKEN", "definitely-wrong")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"score":100,"highestLevelCompleted":1,"crystalsCollected":1}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void corsAllowsConfiguredOriginWithCredentialsAndRejectsOthers() throws Exception {
        // Preflight from an allowed frontend origin.
        mockMvc.perform(options("/api/scores")
                        .header("Origin", "http://localhost:5500")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "content-type,x-xsrf-token"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5500"))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));

        // Actual request from an allowed origin carries the CORS headers.
        mockMvc.perform(get("/api/leaderboard").header("Origin", "http://localhost:5500"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5500"))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));

        // A random website origin is not allowed.
        mockMvc.perform(options("/api/scores")
                        .header("Origin", "https://evil.example.com")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    /* ------------------------------ scores ------------------------------ */

    @Test
    void scoreSubmissionHistoryAndBestWorkForLoggedInPlayer() throws Exception {
        Cookie auth = registerAndGetAuthCookie("scorer");
        submitScore(auth, 1500, 2, 9);
        submitScore(auth, 4200, 4, 11);
        submitScore(auth, 800, 1, 4);

        mockMvc.perform(get("/api/scores/my").cookie(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].score").value(800)) // newest first
                .andExpect(jsonPath("$[2].score").value(1500));

        mockMvc.perform(get("/api/scores/my/best").cookie(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bestScore").value(4200))
                .andExpect(jsonPath("$.highestLevelCompleted").value(4))
                .andExpect(jsonPath("$.crystalsCollected").value(11));
    }

    @Test
    void bestScoreIsZeroesWhenPlayerHasNoScoresYet() throws Exception {
        Cookie auth = registerAndGetAuthCookie("fresh_player");
        mockMvc.perform(get("/api/scores/my/best").cookie(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bestScore").value(0));
        mockMvc.perform(get("/api/scores/my").cookie(auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void scoreSubmissionRequiresAuthentication() throws Exception {
        Cookie csrf = csrfCookie();
        mockMvc.perform(post("/api/scores")
                        .cookie(csrf).header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"score":100,"highestLevelCompleted":1,"crystalsCollected":1}
                                """))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/scores/my")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/scores/my/best")).andExpect(status().isUnauthorized());
    }

    @Test
    void invalidScoresAreRejected() throws Exception {
        Cookie auth = registerAndGetAuthCookie("validator");
        List<String> invalidBodies = List.of(
                "{\"score\":-1,\"highestLevelCompleted\":1,\"crystalsCollected\":0}",
                "{\"score\":999999999,\"highestLevelCompleted\":1,\"crystalsCollected\":0}",
                "{\"score\":100,\"highestLevelCompleted\":0,\"crystalsCollected\":0}",
                "{\"score\":100,\"highestLevelCompleted\":6,\"crystalsCollected\":0}",
                "{\"score\":100,\"highestLevelCompleted\":1,\"crystalsCollected\":-3}",
                "{\"score\":100,\"highestLevelCompleted\":1,\"crystalsCollected\":100000}",
                "{\"highestLevelCompleted\":1,\"crystalsCollected\":0}");
        for (String body : invalidBodies) {
            Cookie csrf = csrfCookie();
            mockMvc.perform(post("/api/scores")
                            .cookie(auth, csrf)
                            .header("X-XSRF-TOKEN", csrf.getValue())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());
        }
        assertThat(gameScoreRepository.count()).isZero();
    }

    @Test
    void scoresAreAssociatedWithTheAuthenticatedPlayerOnly() throws Exception {
        Cookie alice = registerAndGetAuthCookie("alice_runner");
        Cookie bob = registerAndGetAuthCookie("bob_runner");
        submitScore(alice, 3000, 3, 10);

        // Bob sees none of Alice's scores.
        mockMvc.perform(get("/api/scores/my").cookie(bob))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/scores/my/best").cookie(bob))
                .andExpect(jsonPath("$.bestScore").value(0));
    }

    /* ---------------------------- leaderboard ---------------------------- */

    @Test
    void leaderboardOrdersByBestScoreBreaksTiesByEarliestAchievementAndPaginates()
            throws Exception {
        Cookie zoe = registerAndGetAuthCookie("zoe");
        Cookie amy = registerAndGetAuthCookie("amy");
        Cookie max = registerAndGetAuthCookie("max");

        submitScore(zoe, 5000, 3, 10);   // tied best, achieved earlier
        submitScore(amy, 5000, 5, 12);   // tied best, achieved later
        submitScore(amy, 100, 1, 1);     // lower score must not drag her down
        submitScore(max, 9000, 4, 11);   // outright leader

        // Make the achievement times unambiguous (same-millisecond
        // submissions would otherwise fall back to username order).
        jdbcTemplate.update("UPDATE game_scores SET completed_at = ? WHERE score = 5000 "
                        + "AND player_id = (SELECT id FROM players WHERE username = 'zoe')",
                Timestamp.from(Instant.now().minusSeconds(3600)));
        jdbcTemplate.update("UPDATE game_scores SET completed_at = ? WHERE score = 5000 "
                        + "AND player_id = (SELECT id FROM players WHERE username = 'amy')",
                Timestamp.from(Instant.now().minusSeconds(60)));

        // Public endpoint: no auth cookie needed, and no private data.
        mockMvc.perform(get("/api/leaderboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].rank").value(1))
                .andExpect(jsonPath("$.content[0].username").value("max"))
                .andExpect(jsonPath("$.content[0].bestScore").value(9000))
                .andExpect(jsonPath("$.content[1].rank").value(2))
                .andExpect(jsonPath("$.content[1].username").value("zoe")) // earlier tie wins
                .andExpect(jsonPath("$.content[2].rank").value(3))
                .andExpect(jsonPath("$.content[2].username").value("amy"))
                .andExpect(jsonPath("$.content[2].highestLevelCompleted").value(5))
                .andExpect(content().string(not(containsString("@example.com"))))
                .andExpect(content().string(not(containsString("email"))));

        // Pagination: page 2 (index 1) with size 2 holds rank 3 only.
        mockMvc.perform(get("/api/leaderboard?page=1&size=2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].rank").value(3))
                .andExpect(jsonPath("$.content[0].username").value("amy"));
    }

    @Test
    void leaderboardDefaultsToTopTenAndValidatesPagingParameters() throws Exception {
        for (int i = 1; i <= 12; i++) {
            Cookie auth = registerAndGetAuthCookie("runner_" + i);
            submitScore(auth, i * 100, 1, 1);
        }
        mockMvc.perform(get("/api/leaderboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.content.length()").value(10))
                .andExpect(jsonPath("$.content[0].username").value("runner_12"))
                .andExpect(jsonPath("$.totalElements").value(12));

        mockMvc.perform(get("/api/leaderboard?page=-1")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/leaderboard?size=0")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/leaderboard?size=1000")).andExpect(status().isBadRequest());
    }

    /* --------------------------- static frontend --------------------------- */

    @Test
    void backendServesTheExistingGameFrontend() throws Exception {
        // Started from backend/, Spring serves ../frontend at the root so
        // the game and API share one origin (cookies just work).
        // MockMvc does not execute forwards, so assert the forward target
        // here and the actual page content via /index.html (the real
        // server behaviour is covered by the curl end-to-end test).
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/index.html"));
        mockMvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("NEON")));
        mockMvc.perform(get("/js/online.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("neon:game-ended")));
    }

    /* --------------------- health and unknown routes --------------------- */

    @Test
    void healthEndpointIsPublicAndReportsUp() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.application").value("neon-escape-backend"))
                .andExpect(jsonPath("$.database").value("UP"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void unknownApiRouteReturns404Not500() throws Exception {
        mockMvc.perform(get("/api/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"));
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void unknownStaticPathReturns404Not500() throws Exception {
        mockMvc.perform(get("/no-such-page.html"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void wrongMethodOnKnownRouteReturns405() throws Exception {
        Cookie csrf = csrfCookie();
        mockMvc.perform(post("/api/leaderboard")
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status").value(405));
    }
}
