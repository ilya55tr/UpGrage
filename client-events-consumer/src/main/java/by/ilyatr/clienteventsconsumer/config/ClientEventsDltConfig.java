package by.ilyatr.clienteventsconsumer.config;

import by.ilyatr.clienteventsconsumer.event.ClientChangedEvent;
import java.util.Map;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.support.serializer.DelegatingByTypeSerializer;
import org.springframework.kafka.support.serializer.JsonSerializer;

@Configuration
public class ClientEventsDltConfig {

  @Value("${spring.kafka.bootstrap-servers}")
  private String bootstrapServers;

  @Value("${spring.kafka.producer.acks}")
  private String acks;

  @Value("${spring.kafka.producer.retries}")
  private int retries;

  @Value("${app.client-events.dlt-topic}")
  private String dltTopic;

  @Value("${app.client-events.partitions}")
  private int partitions;

  @Bean
  public NewTopic clientEventsDlt() {
    return TopicBuilder.name(dltTopic).partitions(partitions).replicas(1).build();
  }

  @Bean
  public ProducerFactory<Object, Object> dltProducerFactory() {
    Map<String, Object> properties = Map.of(
        ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers,
        ProducerConfig.ACKS_CONFIG, acks,
        ProducerConfig.RETRIES_CONFIG, retries
    );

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
        dltKafkaTemplate, (record, exception) -> new TopicPartition(dltTopic, record.partition())
    );
    recoverer.setFailIfSendResultIsError(true);
    return recoverer;
  }
}
