# Эксплуатация сервиса (operations)

Демо-стек состоит из двух сервисов: REST API на Spring Boot (порт 8080) и MCP-сервер на Python (stdio, без порта).

## Быстрый старт (Compose)

Из корня репозитория:

```bash
docker compose up -d --build
```

Compose читает `.env` из корня репозитория. Обязателен `MOYSKLAD_TOKEN`; для создания заказов нужны
`MOYSKLAD_ORDER_ORGANIZATION_ID` и `MOYSKLAD_ORDER_AGENT_ID`. Шаблон без секретов — `.env.example`:

```bash
cp .env.example .env        # Windows: Copy-Item .env.example .env
# затем заполнить MOYSKLAD_TOKEN и, при необходимости, ID организации/контрагента
```

Проверка, что API поднялся:

```bash
curl http://localhost:8080/health
curl "http://localhost:8080/api/products?size=1"
```

MCP-сервер работает по stdio. `docker compose up -d` поднимает и контейнер `mcp`, но подключать
агента нужно через одноразовый запуск:

```bash
docker compose run --rm mcp
```

Подключение агента и список инструментов — в [mcp-server/README.md](../mcp-server/README.md).

Остановка стека и просмотр логов API:

```bash
docker compose down
docker compose logs -f api
```

## Смоук после подъёма

Три ключевых кейса из тест-плана:

```bash
curl -s http://localhost:8080/health                     # ok
curl -s "http://localhost:8080/api/products?size=1"      # непустой каталог
curl -i http://localhost:8080/api/orders/00000000-0000-0000-0000-000000000000
# 404 ORDER_NOT_FOUND
```

MCP-смоук (`get_catalog` → `get_order`) — см. UC-09/UC-10 в [test-plan.md](test-plan.md).

## Сервисы и порты

| Сервис | Порт | Назначение |
|---|---|---|
| `api` | `8080` | REST API (каталог, остатки, заказы) и `/health` |
| `mcp` | — | MCP-сервер по stdio; внутри compose `MOYSKLAD_API_URL=http://api:8080` |

## Переменные окружения

| Переменная | Обязательна | Назначение |
|---|---|---|
| `MOYSKLAD_TOKEN` | да | токен Remap 1.2 для доступа к МойСклад |
| `MOYSKLAD_ORDER_ORGANIZATION_ID` | нет | UUID организации-продавца для `POST /api/orders` |
| `MOYSKLAD_ORDER_AGENT_ID` | нет | UUID контрагента-покупателя для `POST /api/orders` |
| `SPRING_PROFILES_ACTIVE` | нет | профиль запуска: `dev` или `prod` |
| `MOYSKLAD_API_URL` | нет | базовый URL API для MCP-сервера (по умолчанию `http://localhost:8080`) |

Правила безопасности:

- токен хранится **только** в `.env` в корне репозитория (файл в `.gitignore`);
- `.env.example` содержит только плейсхолдеры и коммитится;
- токен нельзя логировать, коммитить и вставлять в код;
- значение `.env` не передаётся в репозиторий и не попадает в отчёты.

## Health-проверки

- `GET /health` → `200` и тело `ok` — быстрая проверка живости.
- `GET /actuator/health` → `{"status":"UP"}` — стандартный health-эндпоинт Actuator.
- В compose у `api` встроен healthcheck: `wget http://localhost:8080/health` каждые 10 секунд
  (start period 40 секунд); `mcp` стартует только после `healthy` у `api`.

## Типовые сбои

| Симптом | Вероятная причина | Что делать |
|---|---|---|
| `502 MOYSKLAD_ERROR` на каталоге или остатках | неверный или отсутствует `MOYSKLAD_TOKEN` | проверить токен в `.env` (МойСклад → Настройки → Токены) и перезапустить `docker compose up -d` |
| `412`/сбой delta, в логе `Delta fetch failed, falling back to full sync` | Remap отклонил delta (например, комбинация `zeroLines` + `changedSince` запрещена, код `1034`) | сбой самовосстанавливается: сервис делает полный отчёт и заменяет снапшот; действия не требуются, но следите за частотой в логах |
| пустой каталог (`items: []`, `total: 0`) | фильтры не подходят аккаунту (группа, тип цены, поиск, `inStockOnly=true`) | посмотреть `GET /api/products/config` и подставить значения оттуда; проверить лог `Assortment cache MISS: N row(s)` — если `0` rows, в аккаунте нет ассортимента |
| MCP-инструмент возвращает «Storefront API is unreachable» | REST не поднят или неверный `MOYSKLAD_API_URL` | проверить `curl http://localhost:8080/health`; в compose URL — `http://api:8080` |
| `500 ORDER_CONFIGURATION_ERROR` на `POST /api/orders` | не заданы `MOYSKLAD_ORDER_ORGANIZATION_ID`/`MOYSKLAD_ORDER_AGENT_ID` | задать их в `.env` и пересоздать контейнер (`docker compose up -d --force-recreate api`) |

## Логи

Где смотреть:

- в compose — `docker compose logs -f api`;
- вне compose — консоль приложения (формат с correlation ID задан в `application.yml`).

Correlation ID: заголовок `X-Correlation-Id` ответа совпадает с идентификатором в каждой строке лога запроса.

Ключевые строки кеша:

- `Assortment cache HIT/MISS: N row(s)` — каталог взят из кеша или перечитан;
- `Current stock cache HIT/MISS (...)` — остатки из кеша, полный отчёт или delta;
- `Delta fetch failed, falling back to full sync` — delta не удалась, выполняется полный отчёт.

Уровни логов по профилям (см. README, раздел «Профили»):

- `dev` — `DEBUG` для приложения и Spring Web;
- `prod` — только `WARN`/`ERROR`, Swagger и OpenAPI отключены.

## Полезные ссылки

- [README.md](../README.md) — запуск, API, конфигурация;
- [docs/test-plan.md](test-plan.md) — сценарии и матрица тестов;
- [mcp-server/README.md](../mcp-server/README.md) — инструменты и подключение MCP;
- [docker-compose.yml](../docker-compose.yml) — описание демо-стека.
