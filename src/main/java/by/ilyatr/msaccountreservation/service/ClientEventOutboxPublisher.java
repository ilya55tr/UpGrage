package by.ilyatr.msaccountreservation.service;

import by.ilyatr.msaccountreservation.entity.ClientEventOutbox;
import by.ilyatr.msaccountreservation.event.ClientChangedEvent;
import by.ilyatr.msaccountreservation.repository.ClientEventOutboxRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Limit;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class ClientEventOutboxPublisher {

  private final ClientEventOutboxRepository outboxRepository;
  private final KafkaTemplate<String, Object> kafkaTemplate;

  @Value("${client-change.kafka.topic}")
  private String topic;

  @Value("${app.client-events.batch-size}")
  private int batchSize;

  @Scheduled(fixedDelayString = "${app.client-events.publish-delay-ms}")
  @SchedulerLock(
      name = "clientEventOutboxPublisher",
      lockAtMostFor = "10m"
  )
  public void publishEvents() {
    List<ClientEventOutbox> events =
        outboxRepository.findByPublishedAtIsNullOrderByOccurredAtAscEventIdAsc(
            Limit.of(batchSize)
        );

    if (events.isEmpty()) {
      return;
    }

    Map<UUID, List<ClientEventOutbox>> eventsByClient = events.stream()
        .collect(Collectors.groupingBy(ClientEventOutbox::getClientId));

    try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
      CompletableFuture<?>[] tasks = eventsByClient.values().stream()
          .map(clientEvents -> CompletableFuture.runAsync(
              () -> publishClientEvents(clientEvents), executor
          ))
          .toArray(CompletableFuture<?>[]::new);

      CompletableFuture.allOf(tasks).join();
    }
  }

  private void publishClientEvents(List<ClientEventOutbox> events) {
    for (ClientEventOutbox event : events) {
      try {
        publishEvent(event);
      } catch (InterruptedException exception) {
        Thread.currentThread().interrupt();
        return;
      } catch (ExecutionException | RuntimeException exception) {
        log.error("Failed to publish event {} for client {}",
            event.getEventId(), event.getClientId(), exception);
        return;
      }
    }
  }

  private void publishEvent(ClientEventOutbox event)
      throws ExecutionException, InterruptedException {
    ClientChangedEvent kafkaEvent = new ClientChangedEvent(
        event.getEventId(),
        event.getClientId(),
        event.getEventType(),
        event.getOccurredAt()
    );

    kafkaTemplate.send(topic, event.getClientId().toString(), kafkaEvent).get();
    event.setPublishedAt(Instant.now());
    outboxRepository.save(event);
  }
}
