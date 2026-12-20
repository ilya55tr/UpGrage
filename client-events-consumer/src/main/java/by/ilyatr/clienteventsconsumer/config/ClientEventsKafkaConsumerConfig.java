package by.ilyatr.clienteventsconsumer.config;

import by.ilyatr.clienteventsconsumer.event.ClientChangedEvent;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.util.backoff.FixedBackOff;

@EnableKafka
@Configuration
@RequiredArgsConstructor
@EnableConfigurationProperties(ClientEventsKafkaProperties.class)
public class ClientEventsKafkaConsumerConfig {

  private final ClientEventsKafkaProperties kafkaProperties;

  @Bean
  public ConsumerFactory<String, ClientChangedEvent> consumerFactory() {
    Map<String, Object> properties = new HashMap<>(kafkaProperties.getConsumer().buildProperties(null));
    properties.putIfAbsent(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaProperties.getBootstrapServers());

    properties.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class);
    properties.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class);
    properties.put(ErrorHandlingDeserializer.KEY_DESERIALIZER_CLASS, kafkaProperties.getConsumer().getKeyDeserializer());
    properties.put(ErrorHandlingDeserializer.VALUE_DESERIALIZER_CLASS, kafkaProperties.getConsumer().getValueDeserializer());

    properties.put(JsonDeserializer.USE_TYPE_INFO_HEADERS, false);
    properties.put(JsonDeserializer.VALUE_DEFAULT_TYPE, ClientChangedEvent.class.getName());

    return new DefaultKafkaConsumerFactory<>(properties);
  }

  @Bean
  public ConcurrentKafkaListenerContainerFactory<String, ClientChangedEvent> clientEventsListenerContainerFactory(
      ConsumerFactory<String, ClientChangedEvent> consumerFactory,
      DefaultErrorHandler errorHandler) {

    ConcurrentKafkaListenerContainerFactory<String, ClientChangedEvent> factory =
        new ConcurrentKafkaListenerContainerFactory<>();
    factory.setConsumerFactory(consumerFactory);
    factory.getContainerProperties().setAckMode(kafkaProperties.getListener().getAckMode());
    factory.setCommonErrorHandler(errorHandler);
    return factory;
  }

  @Bean
  public DefaultErrorHandler errorHandler(DeadLetterPublishingRecoverer recoverer) {
    ClientEventsKafkaProperties.Retry retry = kafkaProperties.getRetry();
    DefaultErrorHandler errorHandler = new DefaultErrorHandler(
        recoverer, new FixedBackOff(retry.getIntervalMs(), retry.getMaxAttempts()));
    errorHandler.setCommitRecovered(true);
    return errorHandler;
  }
}
