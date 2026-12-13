package by.ilyatr.msaccountreservation.unit;

import by.ilyatr.currencyclientstarter.exception.CurrencyApiClientErrorException;
import by.ilyatr.currencyclientstarter.service.CurrencyService;
import by.ilyatr.msaccountreservation.config.AsyncProperties;
import by.ilyatr.msaccountreservation.exception.ClientSummaryOverloaded;
import by.ilyatr.msaccountreservation.exception.ClientSummaryTimeoutException;
import by.ilyatr.msaccountreservation.model.ClientResponse;
import by.ilyatr.msaccountreservation.repository.AccountRepository;
import by.ilyatr.msaccountreservation.service.ClientService;
import by.ilyatr.msaccountreservation.service.ClientSummaryService;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class ClientSummaryServiceUnitTests {

  private static final UUID CLIENT_ID = UUID.randomUUID();
  private static final Duration LONG_TIMEOUT = Duration.ofSeconds(15);

  @Mock
  private ClientService clientService;

  @Mock
  private AccountRepository accountRepository;

  @Mock
  private CurrencyService currencyService;

  @Test
  void loadsClientAndAccountRatesInParallel() throws Exception {
    var client = ClientResponse.builder().id(CLIENT_ID).hasAccounts(true).build();
    var gbpRate = new BigDecimal("115.20");
    var cnyRate = new BigDecimal("12.34");
    var started = new CountDownLatch(3);
    var release = new CountDownLatch(1);
    when(accountRepository.findActiveCurrencyCodes(CLIENT_ID)).thenReturn(List.of("GBP", "CNY"));
    when(clientService.getById(CLIENT_ID))
        .thenAnswer(invocation -> awaitRelease(started, release, client));
    when(currencyService.getExchangeRate("GBP", "RUB"))
        .thenAnswer(invocation -> awaitRelease(started, release, gbpRate));
    when(currencyService.getExchangeRate("CNY", "RUB"))
        .thenAnswer(invocation -> awaitRelease(started, release, cnyRate));

    try (var executor = Executors.newFixedThreadPool(3)) {
      var service = createService(executor, LONG_TIMEOUT, LONG_TIMEOUT);
      var summary = service.getSummary(CLIENT_ID);
      try {
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(summary).isNotDone();
      } finally {
        release.countDown();
      }

      var response = summary.get(5, TimeUnit.SECONDS);
      assertThat(response.getClient()).isEqualTo(client);
      assertThat(response.getExchangeRates()).isEqualTo(Map.of("GBP/RUB", gbpRate, "CNY/RUB", cnyRate));
    }
  }

  @Test
  void returnsEmptyRatesWhenClientHasNoActiveAccounts() throws Exception {
    var client = ClientResponse.builder().id(CLIENT_ID).hasAccounts(false).build();
    when(clientService.getById(CLIENT_ID)).thenReturn(client);
    when(accountRepository.findActiveCurrencyCodes(CLIENT_ID)).thenReturn(List.of());

    var response = createService(Runnable::run, LONG_TIMEOUT, LONG_TIMEOUT)
        .getSummary(CLIENT_ID).get(3, TimeUnit.SECONDS);

    assertThat(response.getClient()).isEqualTo(client);
    assertThat(response.getExchangeRates()).isEmpty();
    verifyNoInteractions(currencyService);
  }

  @Test
  void preservesCurrencyApiException() {
    var currencyError = new CurrencyApiClientErrorException(404, "Unknown currency");
    when(accountRepository.findActiveCurrencyCodes(CLIENT_ID)).thenReturn(List.of("GBP"));
    when(currencyService.getExchangeRate("GBP", "RUB")).thenThrow(currencyError);

    var summary = createService(Runnable::run, LONG_TIMEOUT, LONG_TIMEOUT).getSummary(CLIENT_ID);

    assertThatThrownBy(() -> summary.get(3, TimeUnit.SECONDS))
        .isInstanceOf(ExecutionException.class)
        .hasCause(currencyError);
  }

  @Test
  void propagatesAccountLookupFailureWithoutRequestingRates() {
    var failure = new IllegalStateException("Account lookup failed");
    when(accountRepository.findActiveCurrencyCodes(CLIENT_ID)).thenThrow(failure);

    var summary = createService(Runnable::run, LONG_TIMEOUT, LONG_TIMEOUT).getSummary(CLIENT_ID);

    assertThatThrownBy(() -> summary.get(3, TimeUnit.SECONDS))
        .isInstanceOf(ExecutionException.class)
        .hasCause(failure);
    verifyNoInteractions(currencyService);
  }

  @Test
  void returnsSummaryTimeoutWhenTasksStayQueued() {
    var queue = new ArrayDeque<Runnable>();
    var summary = createService(queue::add, Duration.ofMillis(100), LONG_TIMEOUT)
        .getSummary(CLIENT_ID);

    assertThatThrownBy(() -> summary.get(3, TimeUnit.SECONDS))
        .isInstanceOf(ExecutionException.class)
        .hasCauseInstanceOf(ClientSummaryTimeoutException.class);
  }

  @Test
  void timesOutQueuedRateBeforeSummaryDeadline() {
    var queue = new ArrayDeque<Runnable>();
    when(accountRepository.findActiveCurrencyCodes(CLIENT_ID)).thenReturn(List.of("GBP"));
    var summary = createService(queue::add, LONG_TIMEOUT, Duration.ofSeconds(1))
        .getSummary(CLIENT_ID);

    queue.remove().run();
    queue.remove().run();
    assertThat(queue).hasSize(1);

    assertThatThrownBy(() -> summary.get(5, TimeUnit.SECONDS))
        .isInstanceOf(ExecutionException.class)
        .hasCauseInstanceOf(ClientSummaryTimeoutException.class);
    verifyNoInteractions(currencyService);
  }

  @Test
  void returnsSummaryOverloadedWhenExecutorRejectsTask() {
    Executor busyExecutor = task -> {
      throw new RejectedExecutionException();
    };

    var summary = createService(busyExecutor, LONG_TIMEOUT, LONG_TIMEOUT).getSummary(CLIENT_ID);

    assertThatThrownBy(() -> summary.get(3, TimeUnit.SECONDS))
        .isInstanceOf(ExecutionException.class)
        .hasCauseInstanceOf(ClientSummaryOverloaded.class);
    verifyNoInteractions(clientService, accountRepository, currencyService);
  }

  private <T> T awaitRelease(CountDownLatch started, CountDownLatch release, T value)
      throws InterruptedException {
    started.countDown();
    assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
    return value;
  }

  private ClientSummaryService createService(Executor executor, Duration summaryTimeout,
      Duration taskTimeout) {
    return new ClientSummaryService(clientService, currencyService, accountRepository, executor,
        new AsyncProperties(3, 3, 0, summaryTimeout, taskTimeout));
  }
}
