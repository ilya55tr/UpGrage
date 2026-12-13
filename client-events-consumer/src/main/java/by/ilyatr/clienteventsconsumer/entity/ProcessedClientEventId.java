package by.ilyatr.clienteventsconsumer.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class ProcessedClientEventId implements Serializable {

  @Column(name = "client_id", nullable = false)
  private UUID clientId;

  @Column(name = "event_id", nullable = false)
  private UUID eventId;
}