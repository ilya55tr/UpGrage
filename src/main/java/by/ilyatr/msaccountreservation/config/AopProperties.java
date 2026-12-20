package by.ilyatr.msaccountreservation.config;

import java.util.LinkedHashSet;
import java.util.Set;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.aop")
public class AopProperties {
  private TransactionTiming transactionTiming = new TransactionTiming();
  private ServiceLogging serviceLogging = new ServiceLogging();
  private Masking masking = new Masking();

  @Getter
  @Setter
  public static class TransactionTiming {
    private boolean enabled = true;
  }

  @Getter
  @Setter
  public static class ServiceLogging {
    private boolean enabled = false;
  }

  @Getter
  @Setter
  public static class Masking {
    private String maskValue = "***";
    private Set<String> sensitiveFields = new LinkedHashSet<>(Set.of(
        "fullName",
        "documentNumber",
        "documentSeries",
        "password",
        "secret",
        "token",
        "apiKey",
        "authorization"
    ));
  }

}
