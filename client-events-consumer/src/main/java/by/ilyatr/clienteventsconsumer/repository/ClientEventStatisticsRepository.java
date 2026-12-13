package by.ilyatr.clienteventsconsumer.repository;

import by.ilyatr.clienteventsconsumer.entity.ClientEventStatistics;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClientEventStatisticsRepository extends JpaRepository<ClientEventStatistics, UUID> {

  @Modifying
  @Query(value = """
      INSERT INTO client_event_statistics (client_id, event_count, updated_at)
      VALUES (:clientId, 1, CURRENT_TIMESTAMP)
      ON CONFLICT (client_id)
      DO UPDATE SET
          event_count = client_event_statistics.event_count + 1,
          updated_at = CURRENT_TIMESTAMP
      """, nativeQuery = true)
  void incrementEventCount(@Param("clientId") UUID clientId);
}