package by.ilyatr.clienteventsconsumer.service;

import by.ilyatr.clienteventsconsumer.event.ClientChangedEvent;
import by.ilyatr.clienteventsconsumer.repository.ClientEventStatisticsRepository;
import by.ilyatr.clienteventsconsumer.repository.ProcessedClientEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ClientEventService {

  private final ProcessedClientEventRepository processedClientEventRepository;
  private final ClientEventStatisticsRepository clientEventStatisticsRepository;

  @Transactional
  public void processEvent(ClientChangedEvent event) {
    int inserted = processedClientEventRepository.insertIfAbsent(event.getClientId(), event.getEventId());

    if (inserted == 0) {
      log.debug("Skipping duplicate event {} for client {}", event.getEventId(), event.getClientId());
      return;
    }
    clientEventStatisticsRepository.incrementEventCount(event.getClientId());
  }
}
