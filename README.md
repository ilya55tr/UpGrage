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

# UPG-11. Безопасность (JWT / Keycloak)

Сервис настроен как OAuth2 Resource Server с проверкой JWT-токенов. Все эндпоинты `/api/v1/**` требуют Bearer-токен; `/actuator/health` и `/actuator/prometheus` открыты без авторизации.

## Переменные окружения

| Переменная окружения | По умолчанию | Назначение |
| --- | --- | --- |
| `SECURITY_JWT_ISSUER_URI` | `http://localhost:8180/realms/upgrade` | Ожидаемый издатель токена (`iss`) |
| `SECURITY_JWT_JWK_SET_URI` | `http://localhost:8180/realms/upgrade/protocol/openid-connect/certs` | URL публичных ключей JWKS для проверки подписи |

## Роли и права доступа

Роли извлекаются из claim `realm_access.roles` и маппятся в `ROLE_<NAME>`:

- `USER`, `ADMIN` — доступ к `/api/v1/**` (чтение, создание, обновление);
- `ADMIN` — доступ к `DELETE /api/v1/clients/{clientId}`;
- без токена или с невалидным токеном → `401 Unauthorized`;
- недостаточно прав (например, `DELETE` с ролью `USER`) → `403 Forbidden`.

## Локальный запуск Keycloak и получение токена

Keycloak с преднастроенным realm `upgrade` (файл `keycloak/realm-export.json`) поднимается через Docker Compose на порту `8180`:

```bash
docker compose up -d keycloak
```

Для локальной разработки в realm заведены два service-account клиента (`grant_type=client_credentials`; секреты только для dev-окружения):

- `ms-account-reservation-user` / `user-secret` — роль `USER`;
- `ms-account-reservation-admin` / `admin-secret` — роли `USER`, `ADMIN`.

Получение токена для роли `USER`:

```bash
TOKEN=$(curl -s -X POST "http://localhost:8180/realms/upgrade/protocol/openid-connect/token" \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "grant_type=client_credentials" \
  -d "client_id=ms-account-reservation-user" \
  -d "client_secret=user-secret" | jq -r .access_token)
```

В PowerShell:

```powershell
$token = (Invoke-RestMethod -Method Post `
  -Uri "http://localhost:8180/realms/upgrade/protocol/openid-connect/token" `
  -ContentType "application/x-www-form-urlencoded" `
  -Body @{
    grant_type    = "client_credentials"
    client_id     = "ms-account-reservation-user"
    client_secret = "user-secret"
  }).access_token
```

Для роли `ADMIN` укажите `client_id=ms-account-reservation-admin` и `client_secret=admin-secret`.

## Примеры вызовов API

```bash
# Без токена -> 401
curl -i http://localhost:8080/api/v1/clients

# С валидным токеном -> 200
curl -i http://localhost:8080/api/v1/clients \
  -H "Authorization: Bearer $TOKEN"

# Удаление с ролью USER -> 403 (с ролью ADMIN пройдёт авторизацию)
curl -i -X DELETE http://localhost:8080/api/v1/clients/00000000-0000-0000-0000-000000000000 \
  -H "Authorization: Bearer $TOKEN"

# Actuator на management-порту без токена -> 200
curl -i http://localhost:8081/actuator/health
curl -i http://localhost:8081/actuator/prometheus
```

