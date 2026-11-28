package com.example.tutorconnect.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;

/**
 * API errors use RFC 9457 problem details: {type, title, status, detail, instance}. They also
 * repeat `detail` as `message`, which older clients (the server-rendered pages' scripts) read.
 */
public final class Problems {
  private Problems() {}

  public static ProblemDetail of(HttpStatusCode status, String detail, String path) {
    var problem = ProblemDetail.forStatusAndDetail(status, detail);
    try {
      problem.setInstance(URI.create(path));
    } catch (IllegalArgumentException ignored) {
      // A path that is not a valid URI simply has no `instance`.
    }
    problem.setProperty("message", detail);
    return problem;
  }

  public static ProblemDetail of(
      HttpStatusCode status, String detail, String path, List<Map<String, String>> errors) {
    var problem = of(status, detail, path);
    problem.setProperty("errors", errors);
    return problem;
  }

  /** For security filters and handlers that answer before Spring MVC runs. */
  public static void write(
      HttpServletRequest request, HttpServletResponse response, int status, String detail)
      throws IOException {
    var resolved = HttpStatus.resolve(status);
    String title = resolved == null ? "Error" : resolved.getReasonPhrase();
    response.setStatus(status);
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    response.setCharacterEncoding("UTF-8");
    response
        .getWriter()
        .write(
            "{\"type\":\"about:blank\",\"title\":"
                + json(title)
                + ",\"status\":"
                + status
                + ",\"detail\":"
                + json(detail)
                + ",\"instance\":"
                + json(request.getRequestURI())
                + ",\"message\":"
                + json(detail)
                + "}");
  }

  static String json(String value) {
    var out = new StringBuilder("\"");
    for (char c : value.toCharArray()) {
      switch (c) {
        case '"' -> out.append("\\\"");
        case '\\' -> out.append("\\\\");
        case '\n' -> out.append("\\n");
        case '\r' -> out.append("\\r");
        case '\t' -> out.append("\\t");
        default -> {
          if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
          else out.append(c);
        }
      }
    }
    return out.append('"').toString();
  }
}
