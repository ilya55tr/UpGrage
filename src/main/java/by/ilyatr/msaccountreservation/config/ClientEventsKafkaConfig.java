package by.ilyatr.msaccountreservation.config;

import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;

@Configuration
@RequiredArgsConstructor
@EnableConfigurationProperties(ClientEventsKafkaProperties.class)
public class ClientEventsKafkaConfig {

  private final ClientEventsKafkaProperties kafkaProperties;

  @Bean
  public KafkaAdmin clientEventsKafkaAdmin() {
    return new KafkaAdmin(Map.of(
        AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaProperties.getBootstrapServers()
    ));
  }

  @Bean
  public ProducerFactory<String, Object> producerFactory() {
    Map<String, Object> properties = new HashMap<>(kafkaProperties.getProducer().buildProperties(null));
    properties.putIfAbsent(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaProperties.getBootstrapServers());
    return new DefaultKafkaProducerFactory<>(properties);
  }

  @Bean
  public KafkaTemplate<String, Object> kafkaTemplate(ProducerFactory<String, Object> producerFactory) {
    return new KafkaTemplate<>(producerFactory);
  }

  @Bean
  public NewTopic clientChangedTopic() {
    return TopicBuilder.name(kafkaProperties.getTopic())
        .partitions(kafkaProperties.getPartitions())
        .replicas(1)
        .build();
  }
}