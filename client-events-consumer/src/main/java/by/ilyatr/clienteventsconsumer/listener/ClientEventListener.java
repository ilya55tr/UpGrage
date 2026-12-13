package by.ilyatr.clienteventsconsumer.listener;

import by.ilyatr.clienteventsconsumer.event.ClientChangedEvent;
import by.ilyatr.clienteventsconsumer.service.ClientEventService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ClientEventListener {

  private final ClientEventService clientEventService;

  @KafkaListener(topics = "${app.client-events.topic}")
  public void consume(ClientChangedEvent event, Acknowledgment acknowledgment) {
    log.debug("Received event {} of type {} for client {}", event.getEventId(), event.getType(), event.getClientId());
    clientEventService.processEvent(event);
    acknowledgment.acknowledge();
  }
}
