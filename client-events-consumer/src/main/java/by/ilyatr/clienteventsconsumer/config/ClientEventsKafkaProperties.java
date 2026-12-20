package by.ilyatr.clienteventsconsumer.config;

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
  private String dltTopic;

  private KafkaProperties.Consumer consumer = new KafkaProperties.Consumer();
  private KafkaProperties.Producer producer = new KafkaProperties.Producer();
  private KafkaProperties.Listener listener = new KafkaProperties.Listener();
  private Retry retry = new Retry();

  @Getter
  @Setter
  public static class Retry {
    private long intervalMs;
    private long maxAttempts;
  }
}
