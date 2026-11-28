package com.example.tutorconnect.config;

import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Local setups fall back to public demo secrets (see application.properties and
 * docker-compose.yml). Refuse to start if those fallbacks are still in use while the app points at
 * a non-local database, i.e. a deployment that forgot to set its real secrets.
 */
@Component
public class DemoSecretsGuard {
  static final String DEMO_DB_PASSWORD = "tutorconnect-demo";
  static final String DEMO_NOTIFICATION_TOKEN = "tutorconnect-local-notification-key";
  private static final Pattern MYSQL_HOST = Pattern.compile("^jdbc:mysql://(\\[[^\\]]+\\]|[^/:?]+)");

  public DemoSecretsGuard(Environment env) {
    String url = env.getProperty("spring.datasource.url", "");
    if (!isRemoteDatabase(url)) return;
    var problems = new ArrayList<String>();
    if (DEMO_DB_PASSWORD.equals(env.getProperty("spring.datasource.password")))
      problems.add("DB_PASSWORD");
    if (DEMO_NOTIFICATION_TOKEN.equals(
        env.getProperty("notifications.service-token", DEMO_NOTIFICATION_TOKEN)))
      problems.add("NOTIFICATION_SERVICE_TOKEN");
    if (!problems.isEmpty())
      throw new IllegalStateException(
          "Refusing to start: "
              + String.join(" and ", problems)
              + " still use the public demo value, but the database is not local. Set real"
              + " secrets in the environment.");
  }

  /**
   * True for MySQL hosts outside this machine. Loopback names and single-label hosts (Docker
   * Compose service names such as "db") count as local; H2 is always local.
   */
  static boolean isRemoteDatabase(String url) {
    var m = MYSQL_HOST.matcher(url);
    if (!m.find()) return false;
    String host = m.group(1).toLowerCase(Locale.ROOT);
    return switch (host) {
      case "localhost", "127.0.0.1", "[::1]", "host.docker.internal" -> false;
      default -> host.contains(".");
    };
  }
}
