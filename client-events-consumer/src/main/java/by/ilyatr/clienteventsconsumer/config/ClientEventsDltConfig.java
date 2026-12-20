package by.ilyatr.clienteventsconsumer.config;

import by.ilyatr.clienteventsconsumer.event.ClientChangedEvent;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.support.serializer.DelegatingByTypeSerializer;
import org.springframework.kafka.support.serializer.JsonSerializer;

@Configuration
@RequiredArgsConstructor
@EnableConfigurationProperties(ClientEventsKafkaProperties.class)
public class ClientEventsDltConfig {

  private final ClientEventsKafkaProperties kafkaProperties;

  @Bean
  public KafkaAdmin clientEventsKafkaAdmin() {
    return new KafkaAdmin(Map.of(
        AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaProperties.getBootstrapServers()
    ));
  }

  @Bean
  public NewTopic clientEventsDlt() {
    return TopicBuilder.name(kafkaProperties.getDltTopic())
        .partitions(kafkaProperties.getPartitions())
        .replicas(1)
        .build();
  }

  @Bean
  public ProducerFactory<Object, Object> dltProducerFactory() {
    Map<String, Object> properties = new HashMap<>(kafkaProperties.getProducer().buildProperties(null));
    properties.putIfAbsent(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaProperties.getBootstrapServers());

    return new DefaultKafkaProducerFactory<>(properties,
        new DelegatingByTypeSerializer(Map.of(
            String.class, new StringSerializer(),
            byte[].class, new ByteArraySerializer()
        )),
        new DelegatingByTypeSerializer(Map.of(
            ClientChangedEvent.class, new JsonSerializer<ClientChangedEvent>().noTypeInfo(),
            byte[].class, new ByteArraySerializer()
        )));
  }

  @Bean
  public KafkaTemplate<Object, Object> dltKafkaTemplate(ProducerFactory<Object, Object> dltProducerFactory) {
    return new KafkaTemplate<>(dltProducerFactory);
  }

  @Bean
  public DeadLetterPublishingRecoverer deadLetterPublishingRecoverer(KafkaTemplate<Object, Object> dltKafkaTemplate) {
    DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
        dltKafkaTemplate,
        (record, exception) -> new TopicPartition(kafkaProperties.getDltTopic(), record.partition())
    );
    recoverer.setFailIfSendResultIsError(true);
    return recoverer;
  }
}