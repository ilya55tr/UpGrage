package by.ilyatr.clienteventsconsumer.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import by.ilyatr.clienteventsconsumer.entity.ProcessedClientEventId;
import by.ilyatr.clienteventsconsumer.event.ClientChangedEvent;
import by.ilyatr.clienteventsconsumer.event.ClientEventType;
import by.ilyatr.clienteventsconsumer.repository.ClientEventStatisticsRepository;
import by.ilyatr.clienteventsconsumer.repository.ProcessedClientEventRepository;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.kafka.test.utils.ContainerTestUtils;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
    "client-change.kafka.topic=clients-test",
    "client-change.kafka.dlt-topic=clients-test.DLT",
    "client-change.kafka.retry.interval-ms=50",
    "client-change.kafka.retry.max-attempts=3",
    "client-change.kafka.listener.concurrency=1",
    "client-change.kafka.consumer.group-id=clients-test-group"
})
class ClientEventListenerIntegrationTests {

  @Container
  static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.2");

  @Container
  static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17");

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("client-change.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class TopicConfig {
    @Bean
    NewTopic clientChangedTopic() {
      return TopicBuilder.name("clients-test").partitions(3).replicas(1).build();
    }
  }

  @Autowired
  private KafkaTemplate<Object, Object> template;

  @Autowired
  private KafkaListenerEndpointRegistry listeners;

  @Autowired
  private ProcessedClientEventRepository processed;

  @MockitoSpyBean
  private ClientEventStatisticsRepository statistics;

  private final UUID clientId = UUID.randomUUID();
  private final TopicPartition source = new TopicPartition("clients-test", 1);
  private final TopicPartition dlt = new TopicPartition("clients-test.DLT", 1);
  private Admin admin;
  private KafkaConsumer<String, byte[]> dltReader;

  @BeforeEach
  void connect() {
    // Считаем попытки одного обработчика после назначения ему всех партиций.
    var containers = listeners.getListenerContainers();
    assertThat(containers).hasSize(1);
    ContainerTestUtils.waitForAssignment(containers.iterator().next(), 3);

    Map<String, Object> config = Map.of(
        ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
    admin = Admin.create(config);
    dltReader = new KafkaConsumer<>(config, new StringDeserializer(), new ByteArrayDeserializer());
    dltReader.assign(List.of(dlt));
    dltReader.seek(dlt, dltReader.endOffsets(List.of(dlt)).get(dlt));
  }

  @AfterEach
  void closeClients() {
    dltReader.close();
    admin.close();
  }

  @Test
  void shouldProcessNewEvent() throws Exception {
    var event = event(clientId, ClientEventType.CREATED);
    sendAndAwaitSuccess(event);

    assertThat(processed.existsById(new ProcessedClientEventId(clientId, event.getEventId()))).isTrue();
    assertThat(count(clientId)).isEqualTo(1);
  }

  @Test
  void shouldIgnoreDuplicateEvent() throws Exception {
    var event = event(clientId, ClientEventType.CREATED);
    sendAndAwaitSuccess(event);
    assertThat(count(clientId)).isEqualTo(1);

    sendAndAwaitSuccess(event);

    assertThat(count(clientId)).isEqualTo(1);
    verify(statistics).incrementEventCount(clientId);
  }

  @Test
  void shouldIgnoreOldDuplicateAfterAnotherEvent() throws Exception {
    var created = event(clientId, ClientEventType.CREATED);
    sendAndAwaitSuccess(created);
    sendAndAwaitSuccess(event(clientId, ClientEventType.UPDATED));
    assertThat(count(clientId)).isEqualTo(2);

    sendAndAwaitSuccess(created);

    assertThat(count(clientId)).isEqualTo(2);
  }

  @Test
  void shouldCountDifferentClientsIndependently() throws Exception {
    UUID other = UUID.randomUUID();
    sendAndAwaitSuccess(event(clientId, ClientEventType.CREATED));
    sendAndAwaitSuccess(event(other, ClientEventType.CREATED));
    sendAndAwaitSuccess(event(other, ClientEventType.DELETED));

    assertThat(count(clientId)).isEqualTo(1);
    assertThat(count(other)).isEqualTo(2);
  }

  @Test
  void shouldRollBackRegistrationAndPublishToDltAfterRetries() throws Exception {
    var failed = event(clientId, ClientEventType.UPDATED);
    doThrow(new DataAccessResourceFailureException("Statistics unavailable"))
        .when(statistics).incrementEventCount(clientId);

    sendAndAwaitCommit(clientId, failed);

    var deadLetter = readDeadLetter();
    assertThat(deadLetter.key()).isEqualTo(clientId.toString());
    assertThat(new String(deadLetter.value(), StandardCharsets.UTF_8))
        .contains(failed.getEventId().toString());
    verify(statistics, times(4)).incrementEventCount(clientId);
    assertThat(processed.existsById(new ProcessedClientEventId(clientId, failed.getEventId()))).isFalse();
    assertThat(statistics.existsById(clientId)).isFalse();
  }

  @Test
  void shouldPreserveInvalidJsonInDltAndContinueOnSamePartition() throws Exception {
    byte[] invalid = "{broken".getBytes(StandardCharsets.UTF_8);
    sendAndAwaitCommit(clientId, invalid);

    assertThat(readDeadLetter().value()).isEqualTo(invalid);
    assertThat(statistics.existsById(clientId)).isFalse();

    sendAndAwaitSuccess(event(clientId, ClientEventType.CREATED));
    assertThat(count(clientId)).isEqualTo(1);
  }

  private ClientChangedEvent event(UUID id, ClientEventType type) {
    return new ClientChangedEvent(UUID.randomUUID(), id, type, Instant.now());
  }

  private long count(UUID id) {
    return statistics.findById(id).orElseThrow().getEventCount();
  }

  private void sendAndAwaitSuccess(ClientChangedEvent event) throws Exception {
    sendAndAwaitCommit(event.getClientId(), event);
    assertThat(dltReader.endOffsets(List.of(dlt)).get(dlt)).isEqualTo(dltReader.position(dlt));
  }

  private void sendAndAwaitCommit(UUID id, Object payload) throws Exception {
    var metadata = template.send(source.topic(), source.partition(), id.toString(), payload)
        .get(15, TimeUnit.SECONDS).getRecordMetadata();

    // Счётчик уже равен единице до обработки дубликата. Ждём именно его offset.
    await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
      var offsets = admin.listConsumerGroupOffsets("clients-test-group")
          .partitionsToOffsetAndMetadata().get(5, TimeUnit.SECONDS);
      assertThat(offsets).containsKey(source);
      assertThat(offsets.get(source).offset()).isEqualTo(metadata.offset() + 1);
    });
  }

  private ConsumerRecord<String, byte[]> readDeadLetter() {
    var records = dltReader.poll(Duration.ofSeconds(10)).records(dlt);
    assertThat(records).hasSize(1);
    var record = records.getFirst();
    assertThat(record.headers().lastHeader(KafkaHeaders.DLT_EXCEPTION_FQCN)).isNotNull();
    assertThat(record.headers().lastHeader(KafkaHeaders.DLT_ORIGINAL_OFFSET)).isNotNull();
    return record;
  }
}
