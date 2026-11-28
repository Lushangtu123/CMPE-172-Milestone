package com.example.tutorconnect.security;

import com.example.tutorconnect.exception.Problems;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Actuator: health is public; the Prometheus scrape endpoint needs `Authorization: Bearer
 * <METRICS_TOKEN>`. With no token configured it is closed to everyone.
 */
@Configuration
public class ActuatorSecurityConfig {
  @Bean
  @Order(Ordered.HIGHEST_PRECEDENCE)
  SecurityFilterChain actuatorSecurity(
      HttpSecurity http, @Value("${metrics.scrape-token:}") String token) throws Exception {
    byte[] expected = ("Bearer " + token).getBytes(StandardCharsets.UTF_8);
    return http.securityMatcher("/actuator/**")
        .csrf(c -> c.disable())
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(a -> a.anyRequest().permitAll())
        .addFilterBefore(
            new OncePerRequestFilter() {
              @Override
              protected boolean shouldNotFilter(HttpServletRequest request) {
                return request.getRequestURI().startsWith("/actuator/health");
              }

              @Override
              protected void doFilterInternal(
                  HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                  throws ServletException, IOException {
                String header = request.getHeader("Authorization");
                boolean allowed =
                    !token.isBlank()
                        && header != null
                        && MessageDigest.isEqual(
                            expected, header.getBytes(StandardCharsets.UTF_8));
                if (allowed) chain.doFilter(request, response);
                else Problems.write(request, response, 401, "Metrics require a scrape token.");
              }
            },
            UsernamePasswordAuthenticationFilter.class)
        .build();
  }
}
