package by.ilyatr.msaccountreservation.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import by.ilyatr.msaccountreservation.entity.ClientEventOutbox;
import by.ilyatr.msaccountreservation.entity.enums.ClientStatus;
import by.ilyatr.msaccountreservation.event.ClientEventType;
import by.ilyatr.msaccountreservation.model.CreateClientRequest;
import by.ilyatr.msaccountreservation.model.UpdateClientRequest;
import by.ilyatr.msaccountreservation.repository.ClientEventOutboxRepository;
import by.ilyatr.msaccountreservation.repository.ClientRepository;
import by.ilyatr.msaccountreservation.service.ClientEventOutboxPublisher;
import by.ilyatr.msaccountreservation.service.ClientService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
    "client-change.kafka.topic=clients-outbox-test",
    "client-change.kafka.partitions=3"
})
class ClientEventOutboxPublisherIntegrationTests {

  private static final String TOPIC = "clients-outbox-test";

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

  @MockitoBean
  private TaskScheduler taskScheduler;

  @Autowired
  private ClientService service;

  @Autowired
  private ClientEventOutboxPublisher publisher;

  @Autowired
  private ClientRepository clients;

  @Autowired
  private ClientEventOutboxRepository outbox;

  @Autowired
  private TransactionTemplate transactions;

  @Autowired
  private ObjectMapper mapper;

  private KafkaConsumer<String, String> reader;

  @BeforeEach
  void connect() {
    reader = new KafkaConsumer<>(Map.of(
        ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
        ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false
    ), new StringDeserializer(), new StringDeserializer());
    var partitions = reader.partitionsFor(TOPIC).stream()
        .map(info -> new TopicPartition(TOPIC, info.partition())).toList();
    assertThat(partitions).hasSize(3);
    reader.assign(partitions);
    reader.endOffsets(partitions).forEach(reader::seek);
  }

  @AfterEach
  void closeReader() {
    reader.close();
  }

  @Test
  void shouldPublishCreatedWithClientKeyAndMarkOutbox() throws Exception {
    UUID id = createClient();
    var pending = events(id);
    assertThat(pending).hasSize(1);
    assertThat(pending.getFirst().getPublishedAt()).isNull();

    publisher.publishEvents();

    assertEvent(read(1).getFirst(), id, ClientEventType.CREATED);
    assertThat(outbox.findById(pending.getFirst().getEventId()).orElseThrow().getPublishedAt())
        .isNotNull();
  }

  @Test
  void shouldPublishUpdated() throws Exception {
    UUID id = createAndPublish();
    updateClient(id);

    publisher.publishEvents();

    assertEvent(read(1).getFirst(), id, ClientEventType.UPDATED);
  }

  @Test
  void shouldPublishDeletedAfterSoftDelete() throws Exception {
    UUID id = createAndPublish();
    service.delete(id);

    publisher.publishEvents();

    assertThat(clients.findById(id).orElseThrow().getStatus()).isEqualTo(ClientStatus.DELETED);
    assertEvent(read(1).getFirst(), id, ClientEventType.DELETED);
  }

  @Test
  void shouldPreserveOrderAndSkipPublishedRowsOnNextRun() throws Exception {
    UUID id = createClient();
    updateClient(id);
    service.delete(id);

    publisher.publishEvents();

    var records = read(3);
    assertThat(records).extracting(ConsumerRecord::partition).containsOnly(records.getFirst().partition());
    assertEvent(records.get(0), id, ClientEventType.CREATED);
    assertEvent(records.get(1), id, ClientEventType.UPDATED);
    assertEvent(records.get(2), id, ClientEventType.DELETED);

    var offsets = reader.endOffsets(reader.assignment());
    publisher.publishEvents();
    assertThat(reader.endOffsets(reader.assignment())).isEqualTo(offsets);
  }

  @Test
  void shouldRollBackClientAndOutboxTogether() {
    var offsets = reader.endOffsets(reader.assignment());
    UUID id = transactions.execute(status -> {
      UUID created = createClient();
      assertThat(events(created)).hasSize(1);
      status.setRollbackOnly();
      return created;
    });

    assertThat(clients.existsById(id)).isFalse();
    assertThat(events(id)).isEmpty();
    publisher.publishEvents();
    assertThat(reader.endOffsets(reader.assignment())).isEqualTo(offsets);
  }

  private UUID createClient() {
    return service.create(CreateClientRequest.builder()
        .fullName("Анна Петрова")
        .citizenship("RU")
        .clientType("INDIVIDUAL")
        .documentType("PASSPORT")
        .documentSeries("1234")
        .documentNumber("567890")
        .mdmCode(UUID.randomUUID().getLeastSignificantBits() & Long.MAX_VALUE)
        .build()).getId();
  }

  private UUID createAndPublish() throws Exception {
    UUID id = createClient();
    publisher.publishEvents();
    assertEvent(read(1).getFirst(), id, ClientEventType.CREATED);
    return id;
  }

  private void updateClient(UUID id) {
    service.update(id, UpdateClientRequest.builder().fullName("Анна Иванова").build());
  }

  private List<ClientEventOutbox> events(UUID id) {
    return outbox.findAll().stream().filter(row -> id.equals(row.getClientId())).toList();
  }

  private List<ConsumerRecord<String, String>> read(int count) {
    var records = new ArrayList<ConsumerRecord<String, String>>();
    await().atMost(Duration.ofSeconds(15)).until(() -> {
      reader.poll(Duration.ofMillis(300)).forEach(records::add);
      return records.size() >= count;
    });
    assertThat(records).hasSize(count);
    return records;
  }

  private void assertEvent(ConsumerRecord<String, String> record, UUID id, ClientEventType type)
      throws Exception {
    assertThat(record.key()).isEqualTo(id.toString());
    var json = mapper.readTree(record.value());
    assertThat(json.get("clientId").asText()).isEqualTo(id.toString());
    assertThat(json.get("type").asText()).isEqualTo(type.name());
    var row = outbox.findById(UUID.fromString(json.get("eventId").asText())).orElseThrow();
    assertThat(row.getClientId()).isEqualTo(id);
    assertThat(row.getEventType()).isEqualTo(type);
    assertThat(json.get("occurredAt").isNull()).isFalse();
  }
}
