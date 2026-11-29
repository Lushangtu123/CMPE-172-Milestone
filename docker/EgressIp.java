import java.net.URI;
import java.net.http.*;
import java.time.Duration;

/** Prints this container's public IPv4 address (for the RDS allowlist); prints nothing on failure. */
public class EgressIp {
  public static void main(String[] args) {
    try {
      var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
      var request =
          HttpRequest.newBuilder(URI.create("https://checkip.amazonaws.com"))
              .timeout(Duration.ofSeconds(5))
              .GET()
              .build();
      var response = client.send(request, HttpResponse.BodyHandlers.ofString());
      if (response.statusCode() == 200) System.out.print(response.body().strip());
    } catch (Exception e) {
      // The caller reports the lookup as unavailable.
    }
  }
}
