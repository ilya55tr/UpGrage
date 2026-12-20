package by.ilyatr.clienteventsconsumer.unit;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import by.ilyatr.clienteventsconsumer.event.ClientChangedEvent;
import by.ilyatr.clienteventsconsumer.event.ClientEventType;
import by.ilyatr.clienteventsconsumer.repository.ClientEventStatisticsRepository;
import by.ilyatr.clienteventsconsumer.repository.ProcessedClientEventRepository;
import by.ilyatr.clienteventsconsumer.service.ClientEventService;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

@ExtendWith(MockitoExtension.class)
class ClientEventServiceUnitTests {

  @Mock
  private ProcessedClientEventRepository processed;

  @Mock
  private ClientEventStatisticsRepository statistics;

  @InjectMocks
  private ClientEventService service;

  private final UUID clientId = UUID.randomUUID();
  private final UUID eventId = UUID.randomUUID();
  private final ClientChangedEvent event =
      new ClientChangedEvent(eventId, clientId, ClientEventType.CREATED, Instant.now());

  @Test
  void shouldIncrementCounterForNewEvent() {
    when(processed.insertIfAbsent(clientId, eventId)).thenReturn(1);

    service.processEvent(event);

    verify(statistics).incrementEventCount(clientId);
  }

  @Test
  void shouldSkipDuplicateEvent() {
    when(processed.insertIfAbsent(clientId, eventId)).thenReturn(0);

    service.processEvent(event);

    verify(processed).insertIfAbsent(clientId, eventId);
    verifyNoInteractions(statistics);
  }

  @Test
  void shouldPropagateRegistrationException() {
    var failure = new DataAccessResourceFailureException("Registration failed");
    when(processed.insertIfAbsent(clientId, eventId)).thenThrow(failure);

    assertThatThrownBy(() -> service.processEvent(event)).isSameAs(failure);
    verifyNoInteractions(statistics);
  }

  @Test
  void shouldPropagateStatisticsException() {
    var failure = new DataAccessResourceFailureException("Counter update failed");
    when(processed.insertIfAbsent(clientId, eventId)).thenReturn(1);
    doThrow(failure).when(statistics).incrementEventCount(clientId);

    assertThatThrownBy(() -> service.processEvent(event)).isSameAs(failure);
  }
}
