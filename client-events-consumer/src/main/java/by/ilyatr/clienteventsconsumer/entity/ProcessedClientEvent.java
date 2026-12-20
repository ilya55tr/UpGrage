package by.ilyatr.clienteventsconsumer.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "processed_client_events")
@Getter
@Setter
@NoArgsConstructor
public class ProcessedClientEvent {

  @EmbeddedId
  private ProcessedClientEventId id;

  @Column(name = "processed_at", nullable = false)
  private Instant processedAt;
}
