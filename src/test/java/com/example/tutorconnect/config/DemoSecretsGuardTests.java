package com.example.tutorconnect.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class DemoSecretsGuardTests {
  static MockEnvironment env(String url, String password, String token) {
    var env = new MockEnvironment().withProperty("spring.datasource.url", url);
    if (password != null) env.setProperty("spring.datasource.password", password);
    if (token != null) env.setProperty("notifications.service-token", token);
    return env;
  }

  @Test
  void localDatabasesMayUseDemoSecrets() {
    for (String url :
        new String[] {
          "jdbc:h2:mem:tutorconnect;MODE=MySQL",
          "jdbc:mysql://localhost:3307/tutorconnect",
          "jdbc:mysql://127.0.0.1:3306/tutorconnect",
          "jdbc:mysql://db:3306/tutorconnect?connectionTimeZone=UTC",
        })
      assertThatCode(() -> new DemoSecretsGuard(env(url, "tutorconnect-demo", null)))
          .as(url)
          .doesNotThrowAnyException();
  }

  @Test
  void remoteDatabaseWithDemoSecretsRefusesToStart() {
    String rds = "jdbc:mysql://tc.abc123.us-west-2.rds.amazonaws.com:3306/tutorconnect";
    assertThatThrownBy(() -> new DemoSecretsGuard(env(rds, "tutorconnect-demo", "real-token")))
        .hasMessageContaining("DB_PASSWORD")
        .hasMessageNotContaining("NOTIFICATION_SERVICE_TOKEN");
    assertThatThrownBy(() -> new DemoSecretsGuard(env(rds, "real-password", null)))
        .hasMessageContaining("NOTIFICATION_SERVICE_TOKEN");
    assertThatCode(() -> new DemoSecretsGuard(env(rds, "real-password", "real-token")))
        .doesNotThrowAnyException();
  }

  @Test
  void recognisesRemoteHosts() {
    assertThat(DemoSecretsGuard.isRemoteDatabase("jdbc:mysql://mysql.example.com/db")).isTrue();
    assertThat(DemoSecretsGuard.isRemoteDatabase("jdbc:mysql://10.0.4.12:3306/db")).isTrue();
    assertThat(DemoSecretsGuard.isRemoteDatabase("jdbc:mysql://[::1]:3306/db")).isFalse();
    assertThat(DemoSecretsGuard.isRemoteDatabase("jdbc:h2:mem:x")).isFalse();
  }
}
