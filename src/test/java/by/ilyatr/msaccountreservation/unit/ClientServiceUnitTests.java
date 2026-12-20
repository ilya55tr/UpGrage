package by.ilyatr.msaccountreservation.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import by.ilyatr.msaccountreservation.entity.Client;
import by.ilyatr.msaccountreservation.entity.ClientEventOutbox;
import by.ilyatr.msaccountreservation.entity.enums.ClientStatus;
import by.ilyatr.msaccountreservation.event.ClientEventType;
import by.ilyatr.msaccountreservation.exception.ClientNotFoundException;
import by.ilyatr.msaccountreservation.mapper.ClientMapper;
import by.ilyatr.msaccountreservation.model.CreateClientRequest;
import by.ilyatr.msaccountreservation.model.UpdateClientRequest;
import by.ilyatr.msaccountreservation.repository.AccountRepository;
import by.ilyatr.msaccountreservation.repository.ClientEventOutboxRepository;
import by.ilyatr.msaccountreservation.repository.ClientRepository;
import by.ilyatr.msaccountreservation.service.ClientService;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ClientServiceUnitTests {

  @Mock
  private ClientRepository clients;

  @Mock
  private AccountRepository accounts;

  @Mock
  private ClientMapper mapper;

  @Mock
  private ClientEventOutboxRepository outbox;

  @InjectMocks
  private ClientService service;

  private final Client client = new Client();

  @BeforeEach
  void setUp() {
    client.setId(UUID.randomUUID());
    client.setStatus(ClientStatus.ACTIVE);
  }

  @Test
  void shouldRegisterCreatedEventForSavedClient() {
    var request = CreateClientRequest.builder().mdmCode(100L).build();
    var unsaved = new Client();
    when(mapper.toClient(request)).thenReturn(unsaved);
    when(clients.saveAndFlush(unsaved)).thenReturn(client);

    service.create(request);

    assertRegistered(ClientEventType.CREATED);
  }

  @Test
  void shouldRegisterUpdatedEvent() {
    var request = UpdateClientRequest.builder().fullName("Анна Петрова").build();
    when(clients.findById(client.getId())).thenReturn(Optional.of(client));
    when(mapper.updateClient(request, client)).thenReturn(client);
    when(clients.saveAndFlush(client)).thenReturn(client);

    service.update(client.getId(), request);

    assertRegistered(ClientEventType.UPDATED);
  }

  @Test
  void shouldRegisterDeletedEventForSoftDelete() {
    when(clients.findById(client.getId())).thenReturn(Optional.of(client));

    service.delete(client.getId());

    assertThat(client.getStatus()).isEqualTo(ClientStatus.DELETED);
    verify(clients).save(client);
    assertRegistered(ClientEventType.DELETED);
  }

  @Test
  void shouldNotRegisterEventForMissingClient() {
    assertThatThrownBy(() -> service.delete(client.getId()))
        .isInstanceOf(ClientNotFoundException.class);
    verifyNoInteractions(outbox);
  }

  private void assertRegistered(ClientEventType type) {
    var captor = ArgumentCaptor.forClass(ClientEventOutbox.class);
    verify(outbox).save(captor.capture());
    var row = captor.getValue();
    assertThat(row.getClientId()).isEqualTo(client.getId());
    assertThat(row.getEventType()).isEqualTo(type);
    assertThat(row.getOccurredAt()).isNotNull();
    assertThat(row.getPublishedAt()).isNull();
  }
}
