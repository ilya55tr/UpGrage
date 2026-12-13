package by.ilyatr.clienteventsconsumer.config;

import by.ilyatr.clienteventsconsumer.event.ClientChangedEvent;
import java.util.HashMap;
import java.util.Map;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.util.backoff.FixedBackOff;

@EnableKafka
@Configuration
public class ClientEventsKafkaConsumerConfig {

  @Value("${spring.kafka.bootstrap-servers}")
  private String bootstrapServers;

  @Value("${spring.kafka.consumer.group-id}")
  private String groupId;

  @Value("${spring.kafka.consumer.key-deserializer}")
  private String keyDeserializer;

  @Value("${spring.kafka.consumer.value-deserializer}")
  private String valueDeserializer;

  @Value("${spring.kafka.consumer.auto-offset-reset}")
  private String autoOffsetReset;

  @Value("${spring.kafka.consumer.enable-auto-commit}")
  private boolean enableAutoCommit;

  @Value("${spring.kafka.consumer.max-poll-records}")
  private int maxPollRecords;

  @Value("${spring.kafka.consumer.properties.max.poll.interval.ms}")
  private int maxPollIntervalMs;

  @Value("${spring.kafka.consumer.properties.session.timeout.ms}")
  private int sessionTimeoutMs;

  @Value("${spring.kafka.consumer.properties.heartbeat.interval.ms}")
  private int heartbeatIntervalMs;

  @Value("${spring.kafka.consumer.properties.fetch.min.bytes}")
  private int fetchMinBytes;

  @Value("${spring.kafka.consumer.properties.fetch.max.wait.ms}")
  private int fetchMaxWaitMs;

  @Value("${spring.kafka.listener.concurrency}")
  private int concurrency;

  @Value("${spring.kafka.listener.ack-mode}")
  private ContainerProperties.AckMode ackMode;

  @Value("${app.client-events.retry.interval-ms}")
  private long retryIntervalMs;

  @Value("${app.client-events.retry.max-attempts}")
  private long retryMaxAttempts;

  @Bean
  public ConsumerFactory<String, ClientChangedEvent> consumerFactory() {
    Map<String, Object> properties = new HashMap<>();

    properties.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
    properties.put(ConsumerConfig.GROUP_ID_CONFIG, groupId);
    properties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, autoOffsetReset);
    properties.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, enableAutoCommit);
    properties.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, maxPollRecords);
    properties.put(ConsumerConfig.MAX_POLL_INTERVAL_MS_CONFIG, maxPollIntervalMs);
    properties.put(ConsumerConfig.SESSION_TIMEOUT_MS_CONFIG, sessionTimeoutMs);
    properties.put(ConsumerConfig.HEARTBEAT_INTERVAL_MS_CONFIG, heartbeatIntervalMs);
    properties.put(ConsumerConfig.FETCH_MIN_BYTES_CONFIG, fetchMinBytes);
    properties.put(ConsumerConfig.FETCH_MAX_WAIT_MS_CONFIG, fetchMaxWaitMs);

    properties.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class);

    properties.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class);

    properties.put(ErrorHandlingDeserializer.KEY_DESERIALIZER_CLASS, keyDeserializer);
    properties.put(ErrorHandlingDeserializer.VALUE_DESERIALIZER_CLASS, valueDeserializer);

    properties.put(JsonDeserializer.USE_TYPE_INFO_HEADERS, false);
    properties.put(JsonDeserializer.VALUE_DEFAULT_TYPE, ClientChangedEvent.class.getName());

    return new DefaultKafkaConsumerFactory<>(properties);
  }

  @Bean
  public ConcurrentKafkaListenerContainerFactory<String, ClientChangedEvent> kafkaListenerContainerFactory(
      ConsumerFactory<String, ClientChangedEvent> consumerFactory,
      DefaultErrorHandler errorHandler) {

    ConcurrentKafkaListenerContainerFactory<String, ClientChangedEvent> factory = new ConcurrentKafkaListenerContainerFactory<>();
    factory.setConsumerFactory(consumerFactory);
    factory.setConcurrency(concurrency);
    factory.getContainerProperties().setAckMode(ackMode);
    factory.setCommonErrorHandler(errorHandler);

    return factory;
  }

  @Bean
  public DefaultErrorHandler errorHandler(DeadLetterPublishingRecoverer recoverer) {
    DefaultErrorHandler errorHandler = new DefaultErrorHandler(recoverer, new FixedBackOff(retryIntervalMs, retryMaxAttempts));
    errorHandler.setCommitRecovered(true);
    return errorHandler;
  }
}
