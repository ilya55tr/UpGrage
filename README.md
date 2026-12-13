# UPG-8. Конфигурация Kafka для событий клиентов

## Подключение и топики

| Переменная окружения | По умолчанию | Назначение |
| --- | --- | --- |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | Адрес брокера для обоих приложений |
| `KAFKA_CLIENT_EVENTS_TOPIC` | `client-changed-topic` | События изменения клиентов |
| `KAFKA_CLIENT_EVENTS_DLT_TOPIC` | `client-changed-topic.DLT` | Сообщения, которые не удалось обработать |
| `KAFKA_CLIENT_EVENTS_PARTITIONS` | `3` | Число партиций в каждом топике |

Ключ Kafka — `clientId` в виде строки. Сообщение `ClientChangedEvent` передаётся в JSON и содержит `eventId` и `clientId` (UUID), `type` и `occurredAt` (время события в секундах Unix).

## Producer · ms-account-reservation

| Переменная окружения | По умолчанию | Назначение |
| --- | --- | --- |
| `KAFKA_CLIENT_EVENTS_BATCH_SIZE` | `50` | Максимум событий из Outbox за один запуск |
| `KAFKA_CLIENT_EVENTS_PUBLISH_DELAY_MS` | `1000` | Пауза между запусками шедулера, мс |
| `KAFKA_PRODUCER_ACKS` | `all` | Подтверждение от всех синхронных реплик |
| `KAFKA_PRODUCER_RETRIES` | `3` | Максимум повторных попыток отправки |
| `KAFKA_PRODUCER_ENABLE_IDEMPOTENCE` | `true` | Защита от дубликатов при внутренних повторах producer |
| `KAFKA_PRODUCER_DELIVERY_TIMEOUT_MS` | `120000` | Общий тайм-аут доставки с учётом повторов, мс |

## Consumer · client-events-consumer

| Переменная окружения | По умолчанию | Назначение |
| --- | --- | --- |
| `KAFKA_CONSUMER_GROUP_ID` | `client-events-consumer-group` | Группа потребителей |
| `KAFKA_CONSUMER_CONCURRENCY` | `3` | Число потоков обработки на экземпляр приложения |
| `KAFKA_CONSUMER_MAX_POLL_RECORDS` | `50` | Максимум сообщений за один вызов `poll()` |
| `KAFKA_CONSUMER_AUTO_OFFSET_RESET` | `earliest` | Чтение с начала доступных сообщений при отсутствии действительного offset |
| `KAFKA_CONSUMER_ENABLE_AUTO_COMMIT` | `false` | Автоматическая фиксация offset отключена |
| `KAFKA_CONSUMER_ACK_MODE` | `MANUAL_IMMEDIATE` | Слушатель подтверждает каждое сообщение после commit в PostgreSQL |
| `KAFKA_CONSUMER_RETRY_MAX_ATTEMPTS` | `3` | Число повторов после первой неудачной попытки обработки |
| `KAFKA_CONSUMER_RETRY_INTERVAL_MS` | `1000` | Пауза между повторами, мс |

## Сценарий обработки

| Событие или ситуация | Результат |
| --- | --- |
| Создание, обновление или мягкое удаление клиента | В одной транзакции с изменением клиента в Outbox записывается `CREATED`, `UPDATED` или `DELETED` соответственно. |
| Публикация | Шедулер отправляет события каждого клиента последовательно. После подтверждения Kafka заполняет `published_at`. |
| Новая пара `(client_id, event_id)` | Consumer регистрирует ключ в `processed_client_events` и увеличивает `client_event_statistics.event_count` на 1 в одной транзакции. |
| Повторная доставка | Составной первичный ключ и `ON CONFLICT DO NOTHING` исключают повторный учёт. Consumer подтверждает offset. |
| Ошибка обработки | Транзакция откатывается. После исчерпания повторов сообщение уходит в DLT. Невалидный JSON попадает туда сразу. Offset подтверждается после успешной отправки в DLT. |
