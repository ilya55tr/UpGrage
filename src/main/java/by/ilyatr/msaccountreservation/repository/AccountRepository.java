package by.ilyatr.msaccountreservation.repository;

import by.ilyatr.msaccountreservation.entity.Account;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountRepository extends JpaRepository<Account, UUID> {
  boolean existsByClientIdAndStatusName(UUID clientId, String statusName);
  boolean existsByClientId(UUID clientId);

  @Query("""
      select distinct upper(trim(a.currencyCode))
      from Account a
      where a.client.id = :clientId
      and a.status.name = 'CREATED'
      """)
  List<String> findActiveCurrencyCodes(@Param("clientId") UUID clientId);
}