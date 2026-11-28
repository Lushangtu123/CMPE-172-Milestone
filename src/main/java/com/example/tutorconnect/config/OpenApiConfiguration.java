package com.example.tutorconnect.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Metadata for the generated API description at /v3/api-docs (UI at /swagger-ui.html). */
@Configuration
class OpenApiConfiguration {
  @Bean
  OpenAPI tutorConnectApi() {
    return new OpenAPI()
        .info(
            new Info()
                .title("TutorConnect API")
                .version("1.0")
                .license(new License().name("Portfolio project"))
                .description(
                    """
                    JSON API behind the TutorConnect React app.

                    **Authentication.** Sign in with a form POST to `/login` (`username`, \
                    `password`, header `Accept: application/json`). The session lives in an \
                    HTTP-only cookie.

                    **CSRF.** Every POST needs the token from `GET /api/session` \
                    (`csrf.headerName` / `csrf.token`), sent as a request header. Fetch it \
                    again after signing in or out, because the token rotates.

                    **Times.** All times are UTC and carry a `Z` offset.

                    **Errors.** Errors use RFC 9457 problem details (`application/problem+json`): \
                    `title`, `status`, `detail`, `instance`. Validation errors add `errors` \
                    ([{field, message}]), and 429 responses send `Retry-After`."""));
  }
}
