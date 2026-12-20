package by.ilyatr.clienteventsconsumer.unit;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;

import by.ilyatr.clienteventsconsumer.event.ClientChangedEvent;
import by.ilyatr.clienteventsconsumer.event.ClientEventType;
import by.ilyatr.clienteventsconsumer.listener.ClientEventListener;
import by.ilyatr.clienteventsconsumer.service.ClientEventService;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.support.Acknowledgment;

@ExtendWith(MockitoExtension.class)
class ClientEventListenerUnitTests {

  @Mock
  private ClientEventService service;

  @Mock
  private Acknowledgment acknowledgment;

  @InjectMocks
  private ClientEventListener listener;

  private final ClientChangedEvent event = new ClientChangedEvent(
      UUID.randomUUID(), UUID.randomUUID(), ClientEventType.CREATED, Instant.now());

  @Test
  void shouldAcknowledgeAfterSuccessfulProcessing() {
    listener.consume(event, "clients-test", 0, 0L, event.getClientId().toString(), acknowledgment);

    var order = inOrder(service, acknowledgment);
    order.verify(service).processEvent(event);
    order.verify(acknowledgment).acknowledge();
  }

  @Test
  void shouldNotAcknowledgeWhenProcessingFails() {
    var failure = new IllegalStateException("Processing failed");
    doThrow(failure).when(service).processEvent(event);

    assertThatThrownBy(() -> listener.consume(
        event, "clients-test", 0, 0L, event.getClientId().toString(), acknowledgment))
        .isSameAs(failure);
    verifyNoInteractions(acknowledgment);
  }
}
