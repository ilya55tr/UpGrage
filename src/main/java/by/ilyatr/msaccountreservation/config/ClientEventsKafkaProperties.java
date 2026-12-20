package by.ilyatr.msaccountreservation.config;

import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "client-change.kafka")
public class ClientEventsKafkaProperties {

  private List<String> bootstrapServers = new ArrayList<>();
  private String topic;
  private int partitions;
  private KafkaProperties.Producer producer = new KafkaProperties.Producer();
}
