package by.ilyatr.clienteventsconsumer.listener;

import by.ilyatr.clienteventsconsumer.event.ClientChangedEvent;
import by.ilyatr.clienteventsconsumer.service.ClientEventService;
import io.micrometer.common.lang.Nullable;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import static org.springframework.kafka.support.KafkaHeaders.OFFSET;
import static org.springframework.kafka.support.KafkaHeaders.RECEIVED_KEY;
import static org.springframework.kafka.support.KafkaHeaders.RECEIVED_PARTITION;
import static org.springframework.kafka.support.KafkaHeaders.RECEIVED_TOPIC;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ClientEventListener {

  private final ClientEventService clientEventService;

  @KafkaListener(
      topics = "${client-change.kafka.topic}",
      concurrency = "${client-change.kafka.listener.concurrency}",
      groupId = "${client-change.kafka.consumer.group-id}",
      containerFactory = "clientEventsListenerContainerFactory")
  public void consume(
      @Payload ClientChangedEvent event,
      @Header(RECEIVED_TOPIC) String topic,
      @Header(RECEIVED_PARTITION) int partitionId,
      @Header(OFFSET) long offset,
      @Nullable @Header(RECEIVED_KEY) String key,
      Acknowledgment acknowledgment) {

    log.info("Successfully received message from {}. Partition: {}. Offset: {}. Key: {}. EventId: {}, Type: {}, ClientId: {}",
        topic, partitionId, offset, key, event.getEventId(), event.getType(), event.getClientId());
    clientEventService.processEvent(event);
    acknowledgment.acknowledge();
  }
}