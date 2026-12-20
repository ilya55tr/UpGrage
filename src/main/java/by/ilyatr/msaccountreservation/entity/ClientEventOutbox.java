package by.ilyatr.msaccountreservation.entity;

import by.ilyatr.msaccountreservation.event.ClientEventType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "client_event_outbox")
@Getter
@Setter
@NoArgsConstructor
public class ClientEventOutbox {

  @Id
  @GeneratedValue
  @Column(name = "event_id", nullable = false)
  private UUID eventId;

  @Column(name = "client_id", nullable = false)
  private UUID clientId;

  @Enumerated(EnumType.STRING)
  @Column(name = "event_type", nullable = false)
  private ClientEventType eventType;

  @Column(name = "occurred_at", nullable = false)
  private Instant occurredAt;

  @Column(name = "published_at")
  private Instant publishedAt;
}
