package by.ilyatr.msaccountreservation.service;

import by.ilyatr.currencyclientstarter.service.CurrencyService;
import by.ilyatr.msaccountreservation.config.AsyncProperties;
import by.ilyatr.msaccountreservation.config.ClientSummaryAsyncConfig;
import by.ilyatr.msaccountreservation.exception.ClientSummaryOverloaded;
import by.ilyatr.msaccountreservation.exception.ClientSummaryTimeoutException;
import by.ilyatr.msaccountreservation.model.ClientSummaryResponse;
import by.ilyatr.msaccountreservation.repository.AccountRepository;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class ClientSummaryService {

  private final String TARGET_CURRENCY = "RUB";
  private final ClientService clientService;
  private final CurrencyService currencyService;
  private final AccountRepository accountRepository;
  private final Executor executor;
  private final long timeoutMillis;
  private final long taskTimeoutMillis;

  public ClientSummaryService(
      ClientService clientService,
      CurrencyService currencyService,
      AccountRepository accountRepository,
      @Qualifier(ClientSummaryAsyncConfig.EXECUTOR) Executor executor,
      AsyncProperties asyncProperties
  ) {
    this.clientService = clientService;
    this.currencyService = currencyService;
    this.accountRepository = accountRepository;
    this.executor = executor;
    this.timeoutMillis = asyncProperties.getSummaryTimeout().toMillis();
    this.taskTimeoutMillis = asyncProperties.getTaskTimeout().toMillis();
  }

  public CompletableFuture<ClientSummaryResponse> getSummary(UUID clientId) {
    try {
      var client = submit(clientId, "load-client", () -> clientService.getById(clientId));
      var currencies = submit(clientId, "load-account-currencies", ()-> accountRepository.findActiveCurrencyCodes(clientId));
      var rates = currencies.thenCompose(codes -> loadRates(clientId, codes));

      return client.thenCompose(response -> rates.thenApply(exchangeRates ->
              ClientSummaryResponse.builder()
                  .client(response)
                  .exchangeRates(exchangeRates)
                  .build()))
          .orTimeout(timeoutMillis, TimeUnit.MILLISECONDS)
          .exceptionallyCompose(failure -> {
            Throwable cause = unwrap(failure);
            if (cause instanceof TimeoutException) {
              log.warn("Client summary timed out: clientId={}", clientId);
              return CompletableFuture.failedFuture(new ClientSummaryTimeoutException());
            }
            return CompletableFuture.failedFuture(cause);
          });
    } catch (ClientSummaryOverloaded exception) {
      return CompletableFuture.failedFuture(exception);
    }
  }

  private CompletableFuture<Map<String, BigDecimal>> loadRates(UUID clientId, List<String> currencies)
  {
    Map<String, CompletableFuture<BigDecimal>> requests = new HashMap<>();
    for (String currency : currencies) {
      String pair = currency + "/" + TARGET_CURRENCY;
      var rate = submit(clientId, pair, () -> currencyService.getExchangeRate(currency, TARGET_CURRENCY));
      requests.put(pair, rate);
    }

    return CompletableFuture.allOf(requests.values().toArray(CompletableFuture<?>[]::new))
        .thenApply(result -> {
          Map<String, BigDecimal> rates = new HashMap<>();
          requests.forEach((pair, request) -> rates.put(pair, request.join()));
          return rates;
        });
  }

  private <T> CompletableFuture<T> submit(UUID clientId, String operation, Supplier<T> task) {
    try {
      return CompletableFuture.supplyAsync(task, executor)
          .orTimeout(taskTimeoutMillis, TimeUnit.MILLISECONDS)
          .exceptionallyCompose(failure -> {
            Throwable cause = unwrap(failure);
            log.warn("Client summary task failed: clientId={}, operation={}", clientId, operation, cause);
            if (cause instanceof TimeoutException) {
              return CompletableFuture.failedFuture(new ClientSummaryTimeoutException());
            }
            return CompletableFuture.failedFuture(cause);
          });
    } catch (RejectedExecutionException exception) {
      log.warn("Client summary task rejected: clientId={}, operation={}", clientId, operation);
      throw new ClientSummaryOverloaded();
    }
  }

  private Throwable unwrap(Throwable failure) {
    if (failure instanceof CompletionException && failure.getCause() != null) {
      return failure.getCause();
    }
    return failure;
  }


}
