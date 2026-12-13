package by.ilyatr.msaccountreservation.config;

import java.util.HashMap;
import java.util.Map;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;

@Configuration
public class ClientEventsKafkaConfig {

  @Value("${spring.kafka.bootstrap-servers}")
  private String bootstrapServers;

  @Value("${spring.kafka.producer.key-serializer}")
  private String keySerializer;

  @Value("${spring.kafka.producer.value-serializer}")
  private String valueSerializer;

  @Value("${spring.kafka.producer.acks}")
  private String acks;

  @Value("${spring.kafka.producer.retries}")
  private int retries;

  @Value("${spring.kafka.producer.properties.enable.idempotence}")
  private boolean enableIdempotence;

  @Value("${spring.kafka.producer.properties.retry.backoff.ms}")
  private long retryBackoffMs;

  @Value("${spring.kafka.producer.properties.delivery.timeout.ms}")
  private int deliveryTimeoutMs;

  @Value("${spring.kafka.producer.properties.linger.ms}")
  private long lingerMs;

  @Value("${spring.kafka.producer.properties.request.timeout.ms}")
  private int requestTimeoutMs;

  @Value("${spring.kafka.producer.properties.max.in.flight.requests.per.connection}")
  private int maxInFlightRequestsPerConnection;

  @Value("${app.client-events.topic}")
  private String clientEventsTopic;

  @Value("${app.client-events.partitions}")
  private int partitions;

  @Bean
  public ProducerFactory<String, Object> producerFactory() {
    Map<String, Object> properties = new HashMap<>();
    properties.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
    properties.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, keySerializer);
    properties.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, valueSerializer);
    properties.put(ProducerConfig.ACKS_CONFIG, acks);
    properties.put(ProducerConfig.RETRIES_CONFIG, retries);
    properties.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, enableIdempotence);
    properties.put(ProducerConfig.RETRY_BACKOFF_MS_CONFIG, retryBackoffMs);
    properties.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, deliveryTimeoutMs);
    properties.put(ProducerConfig.LINGER_MS_CONFIG, lingerMs);
    properties.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, requestTimeoutMs);
    properties.put(ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION, maxInFlightRequestsPerConnection);
    return new DefaultKafkaProducerFactory<>(properties);
  }

  @Bean
  public KafkaTemplate<String, Object> kafkaTemplate(ProducerFactory<String, Object> producerFactory)
  {
    return new KafkaTemplate<>(producerFactory);
  }

  @Bean
  public NewTopic clientChangedTopic() {
    return TopicBuilder.name(clientEventsTopic)
        .partitions(partitions)
        .replicas(1)
        .build();
  }
}
