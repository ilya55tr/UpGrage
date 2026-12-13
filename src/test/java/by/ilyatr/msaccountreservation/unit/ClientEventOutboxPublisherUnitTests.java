package by.ilyatr.msaccountreservation.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import by.ilyatr.msaccountreservation.entity.ClientEventOutbox;
import by.ilyatr.msaccountreservation.event.ClientChangedEvent;
import by.ilyatr.msaccountreservation.event.ClientEventType;
import by.ilyatr.msaccountreservation.repository.ClientEventOutboxRepository;
import by.ilyatr.msaccountreservation.service.ClientEventOutboxPublisher;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Limit;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ClientEventOutboxPublisherUnitTests {

  private static final String TOPIC = "clients-test";

  @Mock
  private ClientEventOutboxRepository outbox;

  @Mock
  private KafkaTemplate<String, Object> kafka;

  @InjectMocks
  private ClientEventOutboxPublisher publisher;

  private final UUID clientId = UUID.randomUUID();

  @BeforeEach
  void configurePublisher() {
    ReflectionTestUtils.setField(publisher, "topic", TOPIC);
    ReflectionTestUtils.setField(publisher, "batchSize", 7);
  }

  @Test
  void shouldRespectBatchSizeAndSkipEmptyOutbox() {
    publisher.publishEvents();

    verify(outbox).findByPublishedAtIsNullOrderByOccurredAtAscEventIdAsc(Limit.of(7));
    verifyNoInteractions(kafka);
  }

  @Test
  void shouldMapOutboxToEventAndUseClientIdAsKey() {
    var row = row(clientId, ClientEventType.UPDATED);
    pending(row);
    succeedFor(clientId);

    publisher.publishEvents();

    var captor = ArgumentCaptor.forClass(ClientChangedEvent.class);
    verify(kafka).send(eq(TOPIC), eq(clientId.toString()), captor.capture());
    var message = captor.getValue();
    assertThat(message.getClientId()).isEqualTo(clientId);
    assertThat(message.getEventId()).isEqualTo(row.getEventId());
    assertThat(message.getType()).isEqualTo(row.getEventType());
    assertThat(message.getOccurredAt()).isEqualTo(row.getOccurredAt());
  }

  @Test
  void shouldMarkPublishedOnlyAfterBrokerConfirmation() throws Exception {
    var row = row(clientId, ClientEventType.CREATED);
    pending(row);
    var sent = new CountDownLatch(1);
    var confirmation = new CompletableFuture<SendResult<String, Object>>();
    when(kafka.send(eq(TOPIC), eq(clientId.toString()), any())).thenAnswer(invocation -> {
      sent.countDown();
      return confirmation;
    });

    var task = CompletableFuture.runAsync(publisher::publishEvents);
    try {
      assertThat(sent.await(5, TimeUnit.SECONDS)).isTrue();
      assertThat(row.getPublishedAt()).isNull();
      verify(outbox, never()).save(any());
    } finally {
      confirmation.complete(null);
    }
    task.get(5, TimeUnit.SECONDS);
    verify(outbox).save(row);
    assertThat(row.getPublishedAt()).isNotNull();
  }

  @Test
  void shouldPreserveOrderForSameClient() {
    var first = row(clientId, ClientEventType.CREATED);
    var second = row(clientId, ClientEventType.UPDATED);
    var third = row(clientId, ClientEventType.DELETED);
    pending(first, second, third);
    succeedFor(clientId);

    publisher.publishEvents();

    var captor = ArgumentCaptor.forClass(ClientChangedEvent.class);
    verify(kafka, times(3)).send(eq(TOPIC), eq(clientId.toString()), captor.capture());
    assertThat(captor.getAllValues()).extracting(ClientChangedEvent::getEventId)
        .containsExactly(first.getEventId(), second.getEventId(), third.getEventId());
  }

  @Test
  void shouldLeaveFailedAndSubsequentEventsUnpublished() {
    var first = row(clientId, ClientEventType.CREATED);
    var second = row(clientId, ClientEventType.UPDATED);
    pending(first, second);
    failFor(clientId);

    publisher.publishEvents();

    verify(kafka).send(eq(TOPIC), eq(clientId.toString()), any());
    verify(outbox, never()).save(any());
    assertThat(first.getPublishedAt()).isNull();
    assertThat(second.getPublishedAt()).isNull();
  }

  @Test
  void shouldContinuePublishingForOtherClients() {
    var failed = row(clientId, ClientEventType.CREATED);
    var other = row(UUID.randomUUID(), ClientEventType.CREATED);
    pending(failed, other);
    failFor(clientId);
    succeedFor(other.getClientId());

    publisher.publishEvents();

    verify(outbox).save(other);
    verify(outbox, never()).save(failed);
    assertThat(other.getPublishedAt()).isNotNull();
  }

  private void pending(ClientEventOutbox... rows) {
    when(outbox.findByPublishedAtIsNullOrderByOccurredAtAscEventIdAsc(Limit.of(7)))
        .thenReturn(List.of(rows));
  }

  private void succeedFor(UUID id) {
    when(kafka.send(eq(TOPIC), eq(id.toString()), any()))
        .thenReturn(CompletableFuture.completedFuture(null));
  }

  private void failFor(UUID id) {
    when(kafka.send(eq(TOPIC), eq(id.toString()), any()))
        .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("Kafka unavailable")));
  }

  private ClientEventOutbox row(UUID id, ClientEventType type) {
    var row = new ClientEventOutbox();
    row.setClientId(id);
    row.setEventId(UUID.randomUUID());
    row.setEventType(type);
    row.setOccurredAt(Instant.now());
    return row;
  }
}
