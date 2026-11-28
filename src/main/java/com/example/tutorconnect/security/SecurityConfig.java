package com.example.tutorconnect.security;

import com.example.tutorconnect.exception.TooManyRequestsException;
import com.example.tutorconnect.ratelimit.LoginThrottle;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
public class SecurityConfig {
  /**
   * The server-rendered pages load only same-origin CSS/JS with no inline code, so the policy
   * can stay strict. (The React app is served by Vercel and is not covered by this header.)
   */
  static final String CONTENT_SECURITY_POLICY =
      "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:;"
          + " font-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'self';"
          + " form-action 'self'; frame-ancestors 'none'";

  @Bean
  PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
  }

  @Bean
  UserDetailsService userDetailsService(JdbcTemplate jdbc) {
    return email ->
        jdbc
            .query(
                "SELECT user_id,name,email,password_hash,role FROM users WHERE email=?",
                (rs, n) ->
                    new Account(
                        rs.getLong("user_id"),
                        rs.getString("name"),
                        rs.getString("email"),
                        rs.getString("password_hash"),
                        rs.getString("role")),
                email)
            .stream()
            .findFirst()
            .orElseThrow(() -> new UsernameNotFoundException("Invalid credentials"));
  }

  @Bean
  @org.springframework.core.annotation.Order(2)
  SecurityFilterChain security(HttpSecurity http, LoginThrottle throttle) throws Exception {
    http.addFilterBefore(loginThrottleFilter(throttle), UsernamePasswordAuthenticationFilter.class)
        .headers(
            h ->
                h.contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
                    .referrerPolicy(r -> r.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                    .addHeaderWriter(
                        new StaticHeadersWriter(
                            "Permissions-Policy",
                            "camera=(), microphone=(), geolocation=(), payment=()")))
        .authorizeHttpRequests(
            a ->
                a.requestMatchers(
                        "/",
                        "/login",
                        "/slots",
                        "/assets/**",
                        "/api/home",
                        "/api/slots",
                        "/api/slots/*",
                        "/api/catalog",
                        "/api/session",
                        "/health",
                        "/error")
                    .permitAll()
                    .requestMatchers("/customer/**", "/api/customer/**")
                    .hasRole("CUSTOMER")
                    .requestMatchers("/provider/**", "/api/provider/**")
                    .hasRole("PROVIDER")
                    .anyRequest()
                    .authenticated())
        .formLogin(
            f ->
                f.loginPage("/login")
                    .successHandler(loginDestination(throttle))
                    .failureHandler(
                        (req, res, ex) -> {
                          throttle.failed(req.getParameter("username"), req.getRemoteAddr());
                          if (wantsJson(req)) {
                            res.setStatus(401);
                            res.setContentType("application/json");
                            res.getWriter()
                                .write(
                                    "{\"status\":401,\"message\":\"Invalid email or password.\"}");
                          } else res.sendRedirect("/login?error");
                        })
                    .permitAll())
        .logout(
            l ->
                l.logoutSuccessHandler(
                    (req, res, auth) -> {
                      if (wantsJson(req)) res.setStatus(204);
                      else res.sendRedirect("/login?logout");
                    }))
        .exceptionHandling(
            e ->
                e.authenticationEntryPoint(
                        (req, res, ex) -> {
                          if (req.getRequestURI().startsWith("/api/") || wantsJson(req)) {
                            res.setStatus(401);
                            res.setContentType("application/json");
                            res.getWriter()
                                .write("{\"status\":401,\"message\":\"Please log in.\"}");
                          } else res.sendRedirect("/login");
                        })
                    .accessDeniedHandler(
                        (req, res, ex) -> {
                          res.setStatus(403);
                          if (req.getRequestURI().startsWith("/api/") || wantsJson(req)) {
                            res.setContentType("application/json");
                            res.getWriter()
                                .write("{\"status\":403,\"message\":\"Access denied.\"}");
                          } else {
                            res.setContentType("text/html;charset=UTF-8");
                            res.getWriter()
                                .write(
                                    "<!DOCTYPE html><html lang=\"en\"><title>Access"
                                        + " denied</title><h1>Access denied</h1><p>This action is"
                                        + " not available for your account.</p><a"
                                        + " href=\"/slots\">Back to slots</a></html>");
                          }
                        }));
    return http.build();
  }

  private SavedRequestAwareAuthenticationSuccessHandler loginDestination(LoginThrottle throttle) {
    var handler =
        new SavedRequestAwareAuthenticationSuccessHandler() {
          @Override
          public void onAuthenticationSuccess(
              HttpServletRequest request,
              HttpServletResponse response,
              Authentication authentication)
              throws IOException, ServletException {
            throttle.succeeded(authentication.getName());
            if (wantsJson(request)) {
              clearAuthenticationAttributes(request);
              request.getSession().removeAttribute("SPRING_SECURITY_SAVED_REQUEST");
              response.setStatus(204);
            } else super.onAuthenticationSuccess(request, response, authentication);
          }

          @Override
          protected String determineTargetUrl(
              HttpServletRequest request,
              HttpServletResponse response,
              Authentication authentication) {
            return authentication.getAuthorities().stream()
                    .anyMatch(authority -> authority.getAuthority().equals("ROLE_PROVIDER"))
                ? "/provider/dashboard"
                : "/slots";
          }
        };
    handler.setAlwaysUseDefaultTargetUrl(true);
    return handler;
  }

  /** Rejects sign-in attempts while the email or client address is throttled. */
  private static OncePerRequestFilter loginThrottleFilter(LoginThrottle throttle) {
    return new OncePerRequestFilter() {
      @Override
      protected boolean shouldNotFilter(HttpServletRequest request) {
        return !("POST".equals(request.getMethod()) && "/login".equals(request.getServletPath()));
      }

      @Override
      protected void doFilterInternal(
          HttpServletRequest request, HttpServletResponse response, FilterChain chain)
          throws ServletException, IOException {
        long wait =
            throttle.retryAfterSeconds(request.getParameter("username"), request.getRemoteAddr());
        if (wait == 0) {
          chain.doFilter(request, response);
          return;
        }
        response.setHeader("Retry-After", String.valueOf(wait));
        if (wantsJson(request)) {
          response.setStatus(429);
          response.setContentType("application/json");
          response
              .getWriter()
              .write(
                  "{\"status\":429,\"message\":\"Too many sign-in attempts. Try again in "
                      + TooManyRequestsException.describeWait(wait)
                      + ".\"}");
        } else response.sendRedirect("/login?locked");
      }
    };
  }

  private static boolean wantsJson(HttpServletRequest request) {
    String accept = request.getHeader("Accept");
    return accept != null && accept.contains("application/json");
  }
}
