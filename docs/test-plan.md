# API Test Plan — Sprint 8

Документ описывает все текущие эндпоинты витрины, ожидаемые HTTP-статусы, edge cases
и результаты аудита обработки ошибок и fallback'ов.

План написан для целевого состояния Sprint 8 (stateless backend, заказы). Все поведения
Sprint 8 (SRP/ошибки — PR #105, заказы/stateless — PR #106) слиты в main.

## Базовые соглашения

- Базовый URL: `http://localhost:8080`, данные — реальный учебный аккаунт МойСклад.
- Ошибки — единый формат `ErrorResponse`:
  ```json
  {"code": "ORDER_VALIDATION_FAILED", "message": "..."}
  ```
- Заголовки ответа:
  - `X-Cache: HIT|MISS` — обращался ли запрос в МойСклад (комбинированный статус каталога и остатков);
  - `X-Correlation-Id` — идентификатор запроса, совпадает с логом приложения.
- Управление кешем: `?invalidate=true` или заголовок `X-Force-Refresh: true` (полный сброс каталога и остатков).
- Swagger UI: `/swagger-ui/index.html` — контракт должен совпадать с этим документом.

## Матрица кодов ошибок

| Код | HTTP | Когда |
|---|---|---|
| `VALIDATION_ERROR` | 400 | нарушена bean-валидация или тело не читается (malformed/missing JSON) |
| `INVALID_CATALOG_OPTION` | 400 | неизвестные `priceType`, `groups`, `fields`, `q`, `sortBy`, `order` |
| `INVALID_PAGINATION` | 400 | неверные `page` / `size` |
| `NOT_FOUND` | 404 | путь или статический ресурс не найден (#105) |
| `ORDER_VALIDATION_FAILED` | 409 | при создании заказа не хватает остатка (заказ не создан) |
| `INTERNAL_ERROR` | 500 | непредвиденная ошибка; клиенту — общий текст, без внутренних деталей (#105) |
| `ORDER_CONFIGURATION_ERROR` | 500 | не заданы организация/контрагент для заказов |
| `MOYSKLAD_ERROR` | 502 | Remap вернул ошибку или недоступен; в логе — статус и тело ответа Remap |

## Эндпоинты

### GET /api/products

Параметры (все необязательные): `priceType`, `groups`, `q`, `fields`, `inStockOnly`,
`sortBy` (`name|article|group|price|stock`), `order` (`asc|desc`), `page` (с нуля),
`size` (1..100), `invalidate`, заголовок `X-Force-Refresh`.

| Сценарий | Ожидание |
|---|---|
| Без параметров | `200`, первая страница, `total` — все товары |
| `?size=1` | `200`, один элемент |
| `?page=99&size=20` | `200`, `items: []`, реальный `total` |
| `?invalidate=true` | `200`, `X-Cache: MISS` (полный сброс) |
| `X-Force-Refresh: true` | `200`, `X-Cache: MISS` |
| повторный запрос в пределах TTL | `200`, `X-Cache: HIT` |
| `?sortBy=unknown` | `400 INVALID_CATALOG_OPTION` |
| `?order=sideways` | `400 INVALID_CATALOG_OPTION` |
| `?priceType=<несуществующий>` | `400 INVALID_CATALOG_OPTION` |
| `?page=-1` или `?size=0`/`101` | `400 INVALID_PAGINATION` |
| `?q=неттакоготовара` | `200`, `items: []`, `total: 0` |
| `?q=<101+ символов>` | `400 INVALID_CATALOG_OPTION` |
| МойСклад недоступен при пустом кеше | `502 MOYSKLAD_ERROR` |

### GET /api/products/config

| Сценарий | Ожидание |
|---|---|
| Обычный запрос | `200`, доступные типы цен, группы, поля и значения по умолчанию |
| `?invalidate=true` | `200`, `X-Cache: MISS` |
| МойСклад недоступен при пустом кеше | `502 MOYSKLAD_ERROR` |

### POST /api/availability

Тело: `{"positions":[{"id":"<uuid>","quantity":N}]}`. Валидации на DTO нет — поле `id`,
количество — на совести клиента (см. edge cases).

| Сценарий | Ожидание |
|---|---|
| Остатка хватает | `200`, `{"available":true,"missing":[]}` |
| Остатка не хватает | `200`, `available:false`, `missing` с `id/requested/available` |
| Неизвестный товар | `200`, `available:false`, `available: 0` |
| `positions: []` | `200`, `available:true` (пустая проверка валидна) |
| `positions: null` / `{}` | `200`, `available:true` (валидации нет) |
| `quantity: 0` | `200`, `available:true` (валидации нет) |
| пустой `id` | `200`, `available:false`, позиция в `missing` с `id:""` и `available:0` (валидации нет) |
| `quantity: -1` | `200`, `available:true` — отрицательное количество молча считается доступным (known gap / hardening) |
| Некорректный JSON | `400 VALIDATION_ERROR` |
| МойСклад недоступен | `502 MOYSKLAD_ERROR` |

### POST /api/orders/validate

Тело: `{"positions":[{"productId":"<uuid>","quantity":N}]}`; валидация: `@NotEmpty`,
`@NotBlank`, `@Min(1)`.

| Сценарий | Ожидание |
|---|---|
| Всё в наличии | `200`, `{"valid":true,"errors":[]}` |
| Не хватает | `200`, `valid:false`, ошибки с `productId/requested/available/message` и до 3 альтернатив |
| Дубликаты товара | `200`, количества суммируются, одна ошибка на товар |
| Неизвестный товар | `200`, `valid:false`, `available: 0`, сообщение с ID |
| `positions: []` | `400 VALIDATION_ERROR` (`positions must not be empty`) |
| `quantity: 0`/`-1` | `400 VALIDATION_ERROR` (`must be at least 1`) |
| пустой `productId` | `400 VALIDATION_ERROR` (`must not be blank`) |
| Malformed JSON | `400 VALIDATION_ERROR` |
| МойСклад недоступен | `502 MOYSKLAD_ERROR` |

### POST /api/orders

Тело как у `/validate`. Создаёт customer order в МойСклад; требует
`moysklad.orders.organization-id` и `agent-id` (`MOYSKLAD_ORDER_ORGANIZATION_ID`,
`MOYSKLAD_ORDER_AGENT_ID`).

| Сценарий | Ожидание |
|---|---|
| Всё в наличии, конфигурация задана | `201`, `{"id","name","sum"}`; заказ виден в МойСклад |
| Не хватает остатка | `409 ORDER_VALIDATION_FAILED`, заказ НЕ создан |
| Не заданы организация/контрагент | `500 ORDER_CONFIGURATION_ERROR` |
| `positions: []`, `quantity<1`, пустой `productId` | `400 VALIDATION_ERROR` |
| Товар без цены в витрине | `201`, позиция с ценой `0` |
| Remap отвечает 4xx/5xx | `502 MOYSKLAD_ERROR` (статус и тело Remap в логе) |
| МойСклад недоступен | `502 MOYSKLAD_ERROR`, заказ не создан |

Проверка «заказ не создан» при 409: сравнить счётчик заказов в МойСклад до/после
или убедиться, что `createCustomerOrder` не вызывался (юнит-тест `OrderServiceTest`).

### Прочее

| Эндпоинт | Ожидание |
|---|---|
| `GET /health` | `200 ok` |
| `GET /actuator/health` | `200`, `{"status":"UP"}` |
| `/favicon.ico`, неизвестный путь | `404 NOT_FOUND` (#105) |

## Пользовательские сценарии (Sprint 9)

Демонстрационные пользовательские кейсы (Sprint 9 — подготовка к демо снаружи): сквозные
сценарии витрины, кеша, остатков, заказа и тот же путь через MCP, каждый — с шагами,
ожиданием и способом воспроизведения.

### UC-01 — Витрина: конфигурация и каталог (happy path)

**Цель:** показать, что API отдаёт конфигурацию и каталог, пригодные для демонстрации.

**Шаги:**
1. `GET /api/products/config` — взять первый `priceType` и одну группу из ответа.
2. `GET /api/products?priceType=<priceType>&groups=<группа>&fields=name,article,group,price,stock`.

**Ожидание:** оба ответа `200`. `items` содержат только запрошенные поля
(`name`, `article`, `group`, `price`, `stock`); у позиций с ценой `price > 0`; `stock >= 0`;
заголовок `X-Cache` присутствует на обоих ответах.

**Как воспроизвести:**
```bash
curl "http://localhost:8080/api/products/config"
curl "http://localhost:8080/api/products?priceType=Цена%20продажи&groups=Товары&fields=name,article,group,price,stock"
```

### UC-02 — Витрина: фильтры и пагинация (+ негативы)

**Цель:** показать фильтрацию/сортировку/пагинацию и корректные `400` на неверные параметры.

**Шаги:**
1. `?q=<часть названия>` → `200`, `total` согласован с фильтром.
2. `?inStockOnly=true` → `200`, в `items` только позиции с `stock > 0`.
3. `?sortBy=price&order=desc` → `200`, цены убывают.
4. `?page=0&size=5` → `200`, не больше 5 элементов, `total` — реальный.
5. `?page=99&size=20` → `200`, `items: []`, `total` реальный.
6. Негативы: `?sortBy=unknown`, `?order=sideways`, `?priceType=<несуществующий>`.
7. Негативы пагинации: `?page=-1`, `?size=0`, `?size=101`.

**Ожидание:** шаги 1–5 — `200`, `total` не зависит от страницы и согласован с фильтрами
(сортировка выполняется до пагинации). Шаг 6 — `400 INVALID_CATALOG_OPTION`; шаг 7 —
`400 INVALID_PAGINATION` (тело — `ErrorResponse` с `code`/`message`).

**Как воспроизвести:**
```bash
curl "http://localhost:8080/api/products?q=машин"
curl "http://localhost:8080/api/products?inStockOnly=true"
curl "http://localhost:8080/api/products?sortBy=price&order=desc"
curl "http://localhost:8080/api/products?page=0&size=5"
curl "http://localhost:8080/api/products?page=99&size=20"
curl "http://localhost:8080/api/products?sortBy=unknown"
curl "http://localhost:8080/api/products?order=sideways"
curl "http://localhost:8080/api/products?priceType=<несуществующий>"
curl "http://localhost:8080/api/products?page=-1"
curl "http://localhost:8080/api/products?size=0"
curl "http://localhost:8080/api/products?size=101"
```

### UC-03 — Кэш: HIT/MISS и invalidate

**Цель:** показать, что повторные запросы не ходят в МойСклад, а принудительное обновление сбрасывает кеш.

**Шаги:**
1. `GET /api/products?invalidate=true` (или `-H "X-Force-Refresh: true"`).
2. Повторить тот же запрос в пределах `moysklad.stock-cache.ttl`.
3. `GET /api/products` с заголовком `X-Force-Refresh: true`.

**Ожидание:** шаг 1 — `200`, `X-Cache: MISS`; шаг 2 — `200`, `X-Cache: HIT`; шаг 3 — `200`,
`X-Cache: MISS`. В логе: `Assortment cache HIT: N row(s)` / `Assortment cache MISS: N row(s)`
и `Current stock cache HIT: N product(s)` / `Current stock cache MISS (...)` в соответствии с шагом.

**Как воспроизвести:**
```bash
curl -i "http://localhost:8080/api/products?invalidate=true&size=1"
curl -i "http://localhost:8080/api/products?size=1"
curl -i "http://localhost:8080/api/products?size=1" -H "X-Force-Refresh: true"
```
Плюс лог приложения (уровень `INFO`/`DEBUG`) — строки кеша из `StockCache`/`AssortmentCache`.

### UC-04 — Остатки: полный current (full sync)

**Цель:** показать полную загрузку остатков из `/report/stock/all/current`.

**Шаги:**
1. `GET /api/products?invalidate=true&size=1`.

**Ожидание:** `200`, `X-Cache: MISS`; в логе `Current stock cache MISS (full): N product(s)`;
данные — полный отчёт `/report/stock/all/current?stockType=stock` (без `changedSince`).

**Как воспроизвести:**
```bash
curl -i "http://localhost:8080/api/products?invalidate=true&size=1"
```
Плюс лог приложения: строка `Current stock cache MISS (full): ...`.

### UC-05 — Остатки: changedSince в окне ≤24ч (delta merge)

**Цель:** показать, что после TTL сервис подтягивает дельту и мёржит её в снапшот.

**Шаги:**
1. Запустить приложение с коротким TTL: `--moysklad.stock-cache.ttl=PT5S`.
2. Первый запрос `GET /api/products?invalidate=true` — `MISS (full)`.
3. Подождать ≥ 6 секунд.
4. Повторить `GET /api/products` — `MISS (delta ...)`.

**Ожидание:** шаг 2 — `200`, `X-Cache: MISS`, лог `Current stock cache MISS (full): N product(s)`;
шаг 4 — `200`, `X-Cache: MISS`, лог
`Current stock cache MISS (delta since <instant>): X changed product(s), Y product(s) in total`,
ошибок `412` нет, кеш слит с дельтой (изменённые позиции обновлены, остальные сохранены).

**Как воспроизвести:**
```bash
cd moysklad-api
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--moysklad.stock-cache.ttl=PT5S"
```
```bash
curl "http://localhost:8080/api/products?invalidate=true&size=1"
# подождать 6 секунд
curl "http://localhost:8080/api/products?size=1"
```
Плюс лог приложения: строки `MISS (full)` и `MISS (delta since ...)`.

### UC-06 — Остатки: негативы Remap

**Цель:** показать, что сервис корректно обходит ограничения Remap (окно 24ч, формат даты,
`zeroLines` + `changedSince`) и умеет откатываться на полный отчёт.

**Шаги:**
1. Окно > 24ч: запустить приложение с `--moysklad.stock-cache.full-sync-interval=PT5S`,
   после окна выполнить `GET /api/products`.
2. Неверный формат `changedSince`: обратиться в Remap напрямую с датой `05.12.2026`.
3. `zeroLines` вместе с `changedSince`: обратиться в Remap напрямую с валидной датой
   и `include=zeroLines=true`.
4. Сбой delta → fallback: прогнать юнит-тест.

**Ожидание:**
- Шаг 1 — `200`, в логе `Current stock cache MISS (full)`, а не delta: снапшот заменяется
  полным отчётом (юнит-тест `StockCacheTest.get_atExactlyTwentyFourHours_fetchesFullReportAndReplacesCache`).
- Шаг 2 — Remap отвечает `4xx`; сервис сам всегда формирует `changedSince` как
  `yyyy-MM-dd HH:mm:ss` в `Europe/Moscow` и валидную дату не ломает
  (юнит-тест `MoyskladClientTest.getCurrentStocks_changedSince_requestsDeltaInMoscowTimeWithoutZeroLines`).
- Шаг 3 — Remap отвечает `412` (код `1034`); сервис никогда не передаёт эту комбинацию,
  обнулённые остатки приходят в дельте сами
  (юнит-тест `MoyskladClientTest.getCurrentStocks_deltaRejectedWith412_includesMoySkladErrorDetails`).
- Шаг 4 — лог `Delta fetch failed, falling back to full sync`, затем полный отчёт заменяет
  снапшот (юнит-тест `StockCacheTest.get_failedDelta_fallsBackToFullSyncAndReplacesSnapshot`).

**Как воспроизвести:**
```bash
cd moysklad-api
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--moysklad.stock-cache.full-sync-interval=PT5S"
curl "http://localhost:8080/api/products?size=1"
```
```bash
# неверный формат даты — ожидаем 4xx от Remap
curl "https://api.moysklad.ru/api/remap/1.2/report/stock/all/current?stockType=stock&changedSince=05.12.2026" -H "Authorization: Bearer $MOYSKLAD_TOKEN"
# zeroLines + changedSince — ожидаем 412 (код 1034)
curl "https://api.moysklad.ru/api/remap/1.2/report/stock/all/current?stockType=stock&changedSince=<валидная дата>&include=zeroLines=true" -H "Authorization: Bearer $MOYSKLAD_TOKEN"
```
```bash
cd moysklad-api
.\mvnw.cmd test -Dtest=StockCacheTest
.\mvnw.cmd test -Dtest=MoyskladClientTest
```

### UC-07 — Проверка до заказа (POST /api/orders/validate)

**Цель:** показать проверку корзины до оформления: успех, нехватку и негативы валидации.

**Шаги:**
1. Позиции с достаточным остатком → `POST /api/orders/validate`.
2. Позиция с `quantity > stock`.
3. Негативы: `positions: []`, `quantity: 0`, `quantity: -1`, пустой `productId`, malformed JSON.

**Ожидание:** шаг 1 — `200`, `{"valid":true,"errors":[]}`. Шаг 2 — `200`, `valid:false`,
в `errors[]` поля `productId`, `requested`, `available`, `message` и до 3 альтернатив
(`productId`, `name`, `article`, `price`, `stock`). Шаг 3 — `400 VALIDATION_ERROR`
(`positions must not be empty` / `must be at least 1` / `must not be blank` / malformed JSON).

**Как воспроизвести:**
```bash
curl -X POST "http://localhost:8080/api/orders/validate" -H "Content-Type: application/json" -d '{"positions":[{"productId":"<uuid-товара>","quantity":1}]}'
curl -X POST "http://localhost:8080/api/orders/validate" -H "Content-Type: application/json" -d '{"positions":[{"productId":"<uuid-товара>","quantity":9999}]}'
curl -X POST "http://localhost:8080/api/orders/validate" -H "Content-Type: application/json" -d '{"positions":[]}'
curl -X POST "http://localhost:8080/api/orders/validate" -H "Content-Type: application/json" -d '{"positions":[{"productId":"<uuid-товара>","quantity":0}]}'
curl -X POST "http://localhost:8080/api/orders/validate" -H "Content-Type: application/json" -d '{"positions":[{"productId":"<uuid-товара>","quantity":-1}]}'
curl -X POST "http://localhost:8080/api/orders/validate" -H "Content-Type: application/json" -d '{"positions":[{"productId":"","quantity":1}]}'
curl -X POST "http://localhost:8080/api/orders/validate" -H "Content-Type: application/json" -d '{not-json'
```

### UC-08 — Заказ (POST /api/orders)

**Цель:** показать создание реального заказа и отсутствие побочного эффекта при нехватке.

**Шаги:**
1. Задать `MOYSKLAD_ORDER_ORGANIZATION_ID` и `MOYSKLAD_ORDER_AGENT_ID`, выбрать позиции в наличии.
2. `POST /api/orders` с этими позициями.
3. `POST /api/orders` с `quantity > stock`.
4. Перезапустить приложение без `MOYSKLAD_ORDER_ORGANIZATION_ID`/`MOYSKLAD_ORDER_AGENT_ID`
   и повторить `POST /api/orders`.

**Ожидание:** шаг 2 — `201`, `{"id","name","sum"}`, заказ виден в МойСклад. Шаг 3 —
`409 ORDER_VALIDATION_FAILED`, заказ НЕ создан (счётчик заказов до/после не меняется;
юнит-тест `OrderServiceTest.shouldNotCreateOrder_whenValidationFails` — `createCustomerOrder`
не вызывался). Шаг 4 — `500 ORDER_CONFIGURATION_ERROR`.

**Как воспроизвести:**
```bash
curl -X POST "http://localhost:8080/api/orders" -H "Content-Type: application/json" -d '{"positions":[{"productId":"<uuid-товара>","quantity":1}]}'
curl -X POST "http://localhost:8080/api/orders" -H "Content-Type: application/json" -d '{"positions":[{"productId":"<uuid-товара>","quantity":9999}]}'
```
Проверка в МойСклад: раздел «Заказы покупателей» до/после запроса, либо
`.\mvnw.cmd test -Dtest=OrderServiceTest`.

### UC-09 — Тот же сценарий через MCP

**Цель:** показать сквозной сценарий агента через MCP-сервер с теми же данными и ошибками, что и REST.

**Шаги:**
1. Поднять REST API (`cd moysklad-api && .\mvnw.cmd spring-boot:run`) и MCP-сервер
   (`cd mcp-server && python server.py`, транспорт stdio — см. `mcp-server/README.md`),
   подключить агента.
2. Инструмент `get_config` — типы цен, группы, поля.
3. Инструмент `get_catalog` — каталог с фильтрами/сортировкой/пагинацией.
4. Инструмент `check_availability` по выбранным позициям.
5. Инструмент `validate_order` по корзине.
6. Инструмент `create_order` — только если проверка прошла.
7. Инструмент `get_order` — чтение созданного заказа по id.

**Ожидание:** данные и ошибки инструментов совпадают с REST (`ErrorResponse` `code`/`message`);
`create_order` — побочный эффект: реальный заказ в МойСклад (как в UC-08). При нехватке
агент сообщает, чего не хватает, и НЕ вызывает `create_order`.

**Как воспроизвести:** поднять REST API и MCP-сервер, подключить агента
(конфигурация клиента — в `mcp-server/README.md`). Без агента — REST-эквиваленты:
```bash
curl "http://localhost:8080/api/products/config"
curl "http://localhost:8080/api/products?q=машин&inStockOnly=true&size=5"
curl -X POST "http://localhost:8080/api/availability" -H "Content-Type: application/json" -d '{"positions":[{"id":"<uuid-товара>","quantity":1}]}'
curl -X POST "http://localhost:8080/api/orders/validate" -H "Content-Type: application/json" -d '{"positions":[{"productId":"<uuid-товара>","quantity":1}]}'
curl -X POST "http://localhost:8080/api/orders" -H "Content-Type: application/json" -d '{"positions":[{"productId":"<uuid-товара>","quantity":1}]}'
curl "http://localhost:8080/api/orders/<uuid-заказа>"
```

### UC-10 — Чтение заказа (GET /api/orders/{id})

**Цель:** показать чтение созданного заказа и `404` для неизвестного id.

**Шаги:**
1. Создать заказ (`POST /api/orders`) или взять id существующего.
2. `GET /api/orders/{id}`.
3. `GET /api/orders/<несуществующий-uuid>`.

**Ожидание:** шаг 2 — `200` с `id`, `name`, `sum`, `applicable`, `status`, `created`
и `positions` (productId, quantity, price); позиции и сумма совпадают с созданными.
Шаг 3 — `404 ORDER_NOT_FOUND`.

**Как воспроизвести:**
```bash
curl "http://localhost:8080/api/orders/<uuid-заказа>"
curl -i "http://localhost:8080/api/orders/00000000-0000-0000-0000-000000000000"
```

## Негативные сценарии (чек-лист)

Сводный чек-лист негативных сценариев. Для каждого пункта указано фактическое поведение
текущего кода (HTTP-статус, код `ErrorResponse`, тело). Случаи, где поведение отклоняется
от целевого, помечены ссылкой на «Известные ограничения» ниже.

- **Сценарий** — пустая корзина в `/api/availability`. **Шаги** — `POST /api/availability`
  с `{"positions":[]}`. **Ожидаемый результат** — `200`, `{"available":true,"missing":[]}`.
- **Сценарий** — пустая корзина в `/api/orders/validate`. **Шаги** — `POST /api/orders/validate`
  с `{"positions":[]}`. **Ожидаемый результат** — `400 VALIDATION_ERROR`
  (`positions must not be empty`).
- **Сценарий** — пустая корзина в `/api/orders`. **Шаги** — `POST /api/orders` с
  `{"positions":[]}`. **Ожидаемый результат** — `400 VALIDATION_ERROR`
  (`positions must not be empty`).
- **Сценарий** — отрицательное количество в availability. **Шаги** — `POST /api/availability`
  с `quantity:-1`. **Ожидаемый результат** — `200`, `available:true` (молча считается
  доступным; см. ограничения).
- **Сценарий** — отрицательное количество в заказах. **Шаги** — `POST /api/orders/validate`
  или `POST /api/orders` с `quantity:-1`. **Ожидаемый результат** — `400 VALIDATION_ERROR`
  (`must be at least 1`).
- **Сценарий** — `quantity:0` в availability. **Шаги** — `POST /api/availability` с
  `quantity:0`. **Ожидаемый результат** — `200`, `available:true` (валидации нет).
- **Сценарий** — `quantity:0` в заказах. **Шаги** — `POST /api/orders/validate` с
  `quantity:0`. **Ожидаемый результат** — `400 VALIDATION_ERROR` (`must be at least 1`).
- **Сценарий** — пустой `productId` в заказах. **Шаги** — `POST /api/orders/validate` с
  `productId:""`. **Ожидаемый результат** — `400 VALIDATION_ERROR` (`must not be blank`).
- **Сценарий** — пустой `id` в availability. **Шаги** — `POST /api/availability` с
  `{"id":"","quantity":1}`. **Ожидаемый результат** — `200`, `available:false`,
  `missing[0].id:""`, `missing[0].available:0` (валидации нет).
- **Сценарий** — невалидный/неизвестный `productId`. **Шаги** — `POST /api/availability`
  или `/api/orders/validate` с несуществующим UUID. **Ожидаемый результат** — `200`,
  `available:false`/`valid:false`, `available:0`.
- **Сценарий** — `?size=101`. **Шаги** — `GET /api/products?size=101`. **Ожидаемый
  результат** — `400 INVALID_PAGINATION`.
- **Сценарий** — `page` за границей. **Шаги** — `GET /api/products?page=-1`.
  **Ожидаемый результат** — `400 INVALID_PAGINATION`.
- **Сценарий** — нечисловые `page`/`size`. **Шаги** — `GET /api/products?page=abc`.
  **Ожидаемый результат** — `500 INTERNAL_ERROR` (см. ограничения).
- **Сценарий** — неизвестный `sortBy`. **Шаги** — `GET /api/products?sortBy=unknown`.
  **Ожидаемый результат** — `400 INVALID_CATALOG_OPTION`.
- **Сценарий** — неизвестный `order`. **Шаги** — `GET /api/products?order=sideways`.
  **Ожидаемый результат** — `400 INVALID_CATALOG_OPTION`.
- **Сценарий** — неизвестный `priceType`. **Шаги** — `GET /api/products?priceType=<несуществующий>`.
  **Ожидаемый результат** — `400 INVALID_CATALOG_OPTION`.
- **Сценарий** — неизвестный `fields`. **Шаги** — `GET /api/products?fields=unknown`.
  **Ожидаемый результат** — `400 INVALID_CATALOG_OPTION`.
- **Сценарий** — `q` длиннее 100 символов. **Шаги** — `GET /api/products?q=<101+ символов>`.
  **Ожидаемый результат** — `400 INVALID_CATALOG_OPTION`.
- **Сценарий** — malformed JSON. **Шаги** — `POST` с телом `{not-json`. **Ожидаемый
  результат** — `400 VALIDATION_ERROR`.
- **Сценарий** — некорректный `Content-Type`. **Шаги** — `POST /api/availability` с
  `Content-Type: text/plain`. **Ожидаемый результат** — `500 INTERNAL_ERROR`
  (см. ограничения).
- **Сценарий** — МойСклад отвечает HTTP-ошибкой. **Шаги** — `GET /api/products` при
  4xx/5xx от Remap. **Ожидаемый результат** — `502 MOYSKLAD_ERROR`.
- **Сценарий** — МойСклад недоступен по сети. **Шаги** — `GET /api/products` при
  обрыве соединения/таймауте. **Ожидаемый результат** — `500 INTERNAL_ERROR`
  (см. ограничения).
- **Сценарий** — дубликаты позиций. **Шаги** — `POST /api/orders/validate` с двумя
  одинаковыми `productId`. **Ожидаемый результат** — `200`, количества суммируются,
  одна ошибка на товар.

### Известные ограничения (кандидаты на hardening)

Задокументированные gap текущей реализации — не баги тест-плана, а кандидаты на hardening:

- **Сетевой сбой МойСклад** (`ResourceAccessException`/таймаут) при пустом кеше →
  `500 INTERNAL_ERROR` вместо `502 MOYSKLAD_ERROR`: `MoyskladClient` ловит только
  `HttpStatusCodeException`, сетевые ошибки уходят в общий обработчик.
- **Некорректный `Content-Type`** → `500 INTERNAL_ERROR` вместо `415`: нет обработчика
  `HttpMediaTypeNotSupportedException`.
- **Нечисловые `page`/`size`** (`?page=abc`) → `500 INTERNAL_ERROR` вместо
  `400 INVALID_PAGINATION`: нет обработчика `MethodArgumentTypeMismatchException`.
- **Отсутствие bean-валидации в `AvailabilityCheckRequest`**: отрицательные/нулевые
  `quantity` и пустой `id` не отклоняются на входе и дают `available:true` или пустой `id`
  в `missing`.

## Аудит обработки ошибок и fallback'ов

### Что уже есть

1. **Upstream-ошибки — graceful 502.** `MoyskladClient` ловит `HttpStatusCodeException`,
   логирует HTTP-статус и тело ответа Remap (код/сообщение, например `1034`) и бросает
   `MoyskladApiException` → `GlobalExceptionHandler` → `502 MOYSKLAD_ERROR`.
   Клиент не получает сырой стектрейс и не получает `500` на проблемы МойСклад. ✅
2. **Fallback остатков (delta → full).** При любом сбое delta-запроса `StockCache`
   логирует `Delta fetch failed, falling back to full sync` и выполняет полный отчёт,
   который заменяет снапшот. Fallback покрывает 412/400/5xx и сетевые ошибки
   (`RuntimeException`). ✅
3. **Fallback дельты логируется.** Warning и последующий `MISS (full)` видны в логе
   с correlation ID. ✅
4. **Неуспешная загрузка не кешируется.** Если упал и полный отчёт, старый снапшот
   остаётся, следующий запрос повторяет попытку. ✅
5. **Внутренние ошибки не текут клиенту.** Общий обработчик возвращает
   `500 INTERNAL_ERROR` с фиксированным текстом, детали — только в лог (#105). ✅

### Осознанные ограничения

- **У каталога нет fallback**: при недоступности МойСклад `GET /api/products` отвечает
  `502` (показывать нечего — graceful-деградация невозможна без данных). Это
  соответствует правилу «fallback только там, где есть восстановление».
- **У клиента нет явных таймаутов/retry** (`RestClient` использует дефолты). Если нужно
  мягкое деградирование на сетевых сбоях — добавить `connectTimeout`/`readTimeout`
  (кандидат на Sprint 9, не over-engineer сейчас).
- **`POST /api/availability` без bean-валидации** (`id`, `quantity`): отрицательные
  количества дают бессмысленный `missing`. Кандидат на hardening.

### Вывод аудита

Целевое поведение соблюдается: ошибки МойСклад → `502` (не `500`), fallback дельты
присутствует и логируется, внутренние детали наружу не уходят. Недостатков,
требующих немедленного фикса в рамках MVP, не найдено.

## Как прогонять

1. Юнит/интеграционные тесты: `cd moysklad-api && .\mvnw.cmd test` — ожидание `BUILD SUCCESS`
   (в целевом состоянии спринта: 105+ тестов).
2. Ручной прогон по таблицам выше через Postman/Swagger (скрины спринтовых прогонов:
   `docs/screenshots/`).
3. Кеш-сценарий с коротким TTL:
   `.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--moysklad.stock-cache.ttl=PT5S"` —
   первый запрос `MISS (full)`, через 6 секунд `MISS (delta ...)` без `412`.
4. Сценарий недоступности МойСклад: временно неверный токен → все каталоговые/заказные
   запросы должны отвечать `502 MOYSKLAD_ERROR`, а не `500`.
