package by.ilyatr.clienteventsconsumer.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "client_event_statistics")
@Getter
@Setter
@NoArgsConstructor
public class ClientEventStatistics {

  @Id
  @Column(name = "client_id", nullable = false)
  private UUID clientId;

  @Column(name = "event_count", nullable = false)
  private long eventCount;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;
}
