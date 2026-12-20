package by.ilyatr.msaccountreservation.repository;

import by.ilyatr.msaccountreservation.entity.ClientEventOutbox;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClientEventOutboxRepository extends JpaRepository<ClientEventOutbox, UUID> {

  List<ClientEventOutbox> findByPublishedAtIsNullOrderByOccurredAtAscEventIdAsc(
      Limit limit
  );
}
