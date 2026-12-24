package by.ilyatr.msaccountreservation.unit;

import static org.assertj.core.api.Assertions.assertThat;

import by.ilyatr.msaccountreservation.aop.SensitiveDataMasker;
import by.ilyatr.msaccountreservation.aop.ServiceCallLoggingAspect;
import by.ilyatr.msaccountreservation.aop.TransactionTimingAspect;
import by.ilyatr.msaccountreservation.config.AopConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class AopConditionalPropertiesUnitTests {

  private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
      .withBean(MeterRegistry.class, SimpleMeterRegistry::new)
      .withBean(ObjectMapper.class, ObjectMapper::new)
      .withUserConfiguration(
          AopConfig.class,
          SensitiveDataMasker.class,
          TransactionTimingAspect.class,
          ServiceCallLoggingAspect.class
      );

  @Test
  void shouldDisableTransactionTimingAspectWhenPropertyIsFalse() {
    contextRunner
        .withPropertyValues(
            "app.aop.transaction-timing.enabled=false",
            "app.aop.service-logging.enabled=false"
        )
        .run(context -> {
          assertThat(context).doesNotHaveBean(TransactionTimingAspect.class);
          assertThat(context).doesNotHaveBean(ServiceCallLoggingAspect.class);
        });
  }

  @Test
  void shouldEnableBothAspectsWhenPropertiesAreTrue() {
    contextRunner
        .withPropertyValues(
            "app.aop.transaction-timing.enabled=true",
            "app.aop.service-logging.enabled=true"
        )
        .run(context -> {
          assertThat(context).hasSingleBean(TransactionTimingAspect.class);
          assertThat(context).hasSingleBean(ServiceCallLoggingAspect.class);
        });
  }
}
