'use strict';
/*
 * NEON ESCAPE online-features configuration.
 *
 * apiBaseUrl: where the Spring Boot backend lives.
 *
 *   ''                       (default) Same origin as this page. This is
 *                            correct when the backend serves the frontend
 *                            (start the backend from backend/ and open
 *                            http://localhost:8080) and for most real
 *                            deployments behind one domain.
 *
 *   'http://localhost:8080'  Use this when you serve the frontend from a
 *                            separate static server (for example
 *                            `python3 -m http.server 5500` in frontend/)
 *                            while the backend runs on port 8080. That
 *                            origin must also be listed in the backend's
 *                            CORS_ALLOWED_ORIGINS setting.
 *
 * No secrets belong in this file: the JWT is kept in an HttpOnly cookie
 * managed by the backend and is never readable by frontend code.
 */
window.NEON_ESCAPE_CONFIG = {
  apiBaseUrl: ''
};
