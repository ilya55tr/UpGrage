package by.ilyatr.msaccountreservation.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import by.ilyatr.msaccountreservation.aop.ServiceCallLoggingAspect;
import by.ilyatr.msaccountreservation.aop.TransactionTimingAspect;
import by.ilyatr.msaccountreservation.exception.ClientAlreadyExistsException;
import by.ilyatr.msaccountreservation.model.ClientResponse;
import by.ilyatr.msaccountreservation.model.CreateClientRequest;
import by.ilyatr.msaccountreservation.repository.ClientEventOutboxRepository;
import by.ilyatr.msaccountreservation.repository.ClientRepository;
import by.ilyatr.msaccountreservation.service.ClientService;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = {
        "app.aop.transaction-timing.enabled=true",
        "app.aop.service-logging.enabled=true"
    }
)
class AopAspectsIntegrationTests {

  @Container
  static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17");

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
  }

  @MockitoBean
  private TaskScheduler taskScheduler;

  @Autowired
  private ClientService clientService;

  @Autowired
  private ClientRepository clientRepository;

  @Autowired
  private ClientEventOutboxRepository outboxRepository;

  @Autowired
  private MeterRegistry meterRegistry;

  private Logger txLogger;
  private Logger serviceLogger;
  private ListAppender<ILoggingEvent> txAppender;
  private ListAppender<ILoggingEvent> serviceAppender;

  @BeforeEach
  void setUp() {
    outboxRepository.deleteAll();
    clientRepository.deleteAll();

    txLogger = (Logger) LoggerFactory.getLogger(TransactionTimingAspect.class);
    txAppender = new ListAppender<>();
    txAppender.start();
    txLogger.addAppender(txAppender);

    serviceLogger = (Logger) LoggerFactory.getLogger(ServiceCallLoggingAspect.class);
    serviceAppender = new ListAppender<>();
    serviceAppender.start();
    serviceLogger.addAppender(serviceAppender);
  }

  @AfterEach
  void tearDown() {
    txLogger.detachAppender(txAppender);
    serviceLogger.detachAppender(serviceAppender);
  }

  @Test
  void shouldLogAndRecordMetricOnCommittedTransactionAndMaskServiceArgs() {
    long beforeCount = timerCount("create", TransactionTimingAspect.OUTCOME_SUCCESS);
    CreateClientRequest request = buildClientRequest(1001L);

    clientService.create(request);

    long afterCount = timerCount("create", TransactionTimingAspect.OUTCOME_SUCCESS);
    assertThat(afterCount).isEqualTo(beforeCount + 1);

    assertThat(txAppender.list)
        .anySatisfy(event -> {
          assertThat(event.getLevel()).isEqualTo(Level.INFO);
          assertThat(event.getFormattedMessage())
              .contains("class=ClientService")
              .contains("method=create")
              .contains("outcome=success")
              .contains("durationMs=")
              .doesNotContain("Иван Петров")
              .doesNotContain("9876543");
        });

    assertThat(serviceAppender.list)
        .anySatisfy(event -> {
          assertThat(event.getLevel()).isEqualTo(Level.INFO);
          assertThat(event.getFormattedMessage())
              .contains("class=ClientService")
              .contains("method=create")
              .contains("\"fullName\":\"***\"")
              .contains("\"documentNumber\":\"***\"")
              .contains("\"documentSeries\":\"***\"")
              .contains("\"mdmCode\":1001")
              .doesNotContain("Иван Петров")
              .doesNotContain("9876543");
        });
  }

  @Test
  void shouldLogWarnAndRecordRollbackMetricWhenTransactionRollsBack() {
    CreateClientRequest request = buildClientRequest(2002L);
    clientService.create(request);
    txAppender.list.clear();

    long beforeRollbackCount = timerCount("create", TransactionTimingAspect.OUTCOME_ROLLBACK);

    assertThatThrownBy(() -> clientService.create(request))
        .isInstanceOf(ClientAlreadyExistsException.class);

    long afterRollbackCount = timerCount("create", TransactionTimingAspect.OUTCOME_ROLLBACK);
    assertThat(afterRollbackCount).isEqualTo(beforeRollbackCount + 1);

    assertThat(txAppender.list)
        .anySatisfy(event -> {
          assertThat(event.getLevel()).isEqualTo(Level.WARN);
          assertThat(event.getFormattedMessage())
              .contains("class=ClientService")
              .contains("method=create")
              .contains("outcome=rollback")
              .contains("exception=ClientAlreadyExistsException");
        });
  }

  @Test
  void shouldLogServiceCallForTransactionalMethodWithoutCustomAnnotation() {
    ClientResponse created = clientService.create(buildClientRequest(3003L));
    txAppender.list.clear();
    serviceAppender.list.clear();

    boolean exists = clientService.exists(created.getId());

    assertThat(exists).isTrue();
    assertThat(txAppender.list)
        .anySatisfy(event -> assertThat(event.getFormattedMessage())
            .contains("method=exists")
            .contains("outcome=success"));
    assertThat(serviceAppender.list)
        .anySatisfy(event -> assertThat(event.getFormattedMessage())
            .contains("class=ClientService")
            .contains("method=exists")
            .contains("clientId=" + created.getId()));
  }

  private long timerCount(String method, String outcome) {
    Timer timer = meterRegistry.find(TransactionTimingAspect.TRANSACTION_DURATION_METRIC)
        .tag("class", "ClientService")
        .tag("method", method)
        .tag("outcome", outcome)
        .timer();
    return timer != null ? timer.count() : 0L;
  }

  private CreateClientRequest buildClientRequest(Long mdmCode) {
    return CreateClientRequest.builder()
        .fullName("Иван Петров")
        .citizenship("BY")
        .clientType("INDIVIDUAL")
        .documentNumber("9876543")
        .documentSeries("AB")
        .documentType("PASSPORT")
        .mdmCode(mdmCode)
        .build();
  }
}
