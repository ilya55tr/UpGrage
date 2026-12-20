package by.ilyatr.clienteventsconsumer.event;

import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ClientChangedEvent {

  private UUID eventId;
  private UUID clientId;
  private ClientEventType type;
  private Instant occurredAt;

}
