package by.ilyatr.clienteventsconsumer.repository;

import by.ilyatr.clienteventsconsumer.entity.ProcessedClientEvent;
import by.ilyatr.clienteventsconsumer.entity.ProcessedClientEventId;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProcessedClientEventRepository extends JpaRepository<ProcessedClientEvent, ProcessedClientEventId> {

  @Modifying
  @Query(value = """
      INSERT INTO processed_client_events (client_id, event_id, processed_at)
      VALUES (:clientId, :eventId, CURRENT_TIMESTAMP)
      ON CONFLICT (client_id, event_id) DO NOTHING
      """, nativeQuery = true)
  int insertIfAbsent(@Param("clientId") UUID clientId, @Param("eventId") UUID eventId);
}
