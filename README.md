# Java Backend Learning

Учебный репозиторий по программе стажировки: Java, Spring Boot, МойСклад, Agile/Scrum.

## Структура репозитория

```
java-backend-learning/
├── README.md                    ← запуск, env, API
├── docker-compose.yml           ← демо-стек: API + MCP
├── .env.example                 ← шаблон переменных окружения (без секретов)
├── REPORT.md                    ← итоговый отчёт по практике
├── AGENTS.md                    ← инструкции для AI-агента
├── docs/                        ← документация проекта
│   ├── vision.md                ← видение продукта
│   ├── backlog.md               ← Product Backlog
│   ├── test-plan.md             ← план и матрица тестов API
│   ├── operations.md            ← эксплуатация (env, порты, health, сбои, логи)
│   ├── sprint-2.md              ← архив: план Sprint 2
│   ├── agile-scrum.md           ← Agile/Scrum
│   ├── git-workflow.md          ← Git workflow
│   ├── environment.md           ← окружение
│   ├── moysklad.md              ← справочник Remap 1.2
│   ├── semver.md                ← версионирование (SemVer)
│   └── screenshots/
│       └── sprint-7/            ← скриншоты прогона Sprint 7
├── mcp-server/                  ← MCP-обёртка над REST (Python + FastMCP)
│   ├── server.py
│   ├── requirements.txt
│   └── README.md
└── moysklad-api/                ← Spring Boot приложение
    ├── pom.xml
    ├── mvnw / mvnw.cmd          ← Maven Wrapper
    └── src/
        ├── main/java/com/example/moysklad/api/
        │   ├── MoyskladApiApplication.java
        │   ├── client/          ← Remap-клиенты (каталог, остатки, заказы) и Remap-DTO
        │   ├── config/          ← свойства, CorrelationIdFilter
        │   ├── controller/      ← REST-контроллеры, GlobalExceptionHandler
        │   ├── dto/             ← внутренние DTO (records)
        │   ├── exception/       ← доменные исключения
        │   ├── mapper/          ← Remap → внутренние DTO
        │   └── service/         ← бизнес-логика
        ├── main/resources/      ← application.yml, -dev.yml, -prod.yml
        └── test/java/…/service/ ← JUnit 5 + Mockito
```

## Требования

- **JDK 21 LTS** (Temurin)
- **Maven 3.9+**
- **Git** (для клонирования)
- **VS Code** (опционально, но рекомендуется)

### Установка окружения (кратко)

Через SDKMAN:
```
sdk install java 21.0.2-tem
sdk install maven
```

Или напрямую с официальных сайтов:
- Java: https://adoptium.net/temurin/releases/?version=21
- Maven: https://maven.apache.org/download.cgi

## Как собрать

```bash
cd moysklad-api
./mvnw clean package        # Windows: .\mvnw.cmd clean package
```

После успешной сборки в папке `target/` появится `moysklad-api-1.1.0.jar`.

`clean package` заодно прогоняет тесты. Только тесты:

```bash
./mvnw clean test           # Windows: .\mvnw.cmd clean test
```

## Как запустить

Приложению нужен токен МойСклад — см. раздел «Переменные окружения». Скопируйте шаблон
и заполните значения:

```bash
cp .env.example .env        # Windows: Copy-Item .env.example .env
```

### Способ 1: через Maven (рекомендуется)

```bash
cd moysklad-api
./mvnw spring-boot:run      # Windows: .\mvnw.cmd spring-boot:run
```

С профилем разработки (подробные логи, включён Swagger UI):

```bash
SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run
# PowerShell:
$env:SPRING_PROFILES_ACTIVE="dev"; .\mvnw.cmd spring-boot:run
```

Приложение запустится на порту **8080**. Проверка: `curl http://localhost:8080/health` → `ok`.

### Способ 2: через собранный JAR

```bash
cd moysklad-api
./mvnw clean package
java -jar target/moysklad-api-1.1.0.jar --spring.profiles.active=dev
```

### Способ 3: Docker Compose (демо-стек)

Из корня репозитория одной командой:

```bash
docker compose up -d --build
```

Поднимается REST API на порту `8080` и контейнер MCP. Compose читает `.env` из корня
репозитория — обязателен `MOYSKLAD_TOKEN`. Проверка: `curl http://localhost:8080/health` → `ok`.
MCP общается по stdio, поэтому для подключения агента запускайте его отдельно:
`docker compose run --rm mcp`. Остановка стека — `docker compose down`.
Подробности — в [docs/operations.md](docs/operations.md).

### Профили

| Профиль | Назначение | Особенности |
|---|---|---|
| без профиля | базовый запуск | уровень логов по умолчанию, Swagger включён |
| `dev` | локальная разработка | `DEBUG` для приложения и Spring Web |
| `prod` | production | только `WARN`/`ERROR`, Swagger и OpenAPI отключены |

### Swagger / Actuator

- Swagger UI: `http://localhost:8080/swagger-ui/index.html`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`
- Actuator health: `http://localhost:8080/actuator/health`

## 🔌 API

Базовый URL: `http://localhost:8080`.

### GET /health

Проверка живости приложения.

```bash
curl "http://localhost:8080/health"
```

### GET /api/products

Каталог товаров из МойСклад с остатками, отфильтрованный и отсортированный под витрину.
Ответ — страница `{items, total, page, size}`, где `total` — число товаров после фильтрации (до пагинации).

Query-параметры (все необязательные):

| Параметр | Значение по умолчанию | Описание |
|---|---|---|
| `priceType` | первая цена продажи | Тип цены, например `Цена продажи` |
| `groups` | все группы | Список групп через запятую, например `Товары,Услуги` |
| `q` | — | Поиск без учёта регистра по названию и артикулу (до 100 символов) |
| `fields` | все поля | Какие поля вернуть: `name,article,group,price,stock` |
| `inStockOnly` | `false` | Скрыть товары с нулевым остатком |
| `sortBy` | порядок МойСклад | Поле сортировки: `name`, `article`, `group`, `price`, `stock` |
| `order` | `asc` | Направление сортировки: `asc` или `desc` |
| `invalidate` | `false` | Сбросить кеш ассортимента и остатков и загрузить полный отчёт заново |
| `page` | `0` | Номер страницы (с нуля) |
| `size` | `20` | Размер страницы, от 1 до 100 |

Принудительно обновить кеши можно и заголовком `X-Force-Refresh: true` — он действует так же, как `invalidate=true`.

Примеры:

```bash
# вся первая страница
curl "http://localhost:8080/api/products"

# сортировка по цене: сначала самые дорогие
curl "http://localhost:8080/api/products?sortBy=price&order=desc"

# сортировка по названию + только нужные поля
curl "http://localhost:8080/api/products?sortBy=name&order=asc&fields=name,price"

# поиск по названию/артикулу вместе с фильтрами и пагинацией
curl "http://localhost:8080/api/products?q=машин&groups=Товары&inStockOnly=true&sortBy=stock&order=asc&page=0&size=10"

# страница за пределами данных: пустой items, но реальный total
curl "http://localhost:8080/api/products?page=99&size=20"
```

Особенности:

- `sortBy` применяется к значениям, которые попадают в ответ: если поле исключено через `fields`, сортировка по нему не меняет порядок.
- Сортировка выполняется до пагинации, поэтому `total` и содержимое страниц всегда согласованы.
- Некорректные `priceType`, `fields`, `q`, `sortBy`, `order` → `400 INVALID_CATALOG_OPTION`, некорректные `page`/`size` → `400 INVALID_PAGINATION`.

#### Кеширование каталога и остатков

**Каталог** читается из МойСклад **целиком**: Remap отдаёт не больше 1000 строк за запрос, поэтому клиент листает ассортимент страницами `limit` + `offset` до последней страницы. Размер страницы задаётся свойством `moysklad.assortment-page-size` (по умолчанию `1000`). Готовый снапшот хранится в памяти и переиспользуется до инвалидации.

**Остатки** тоже хранятся в памяти, но обновляются по трём порогам:

| Время с последнего обновления | Режим | Что происходит |
|---|---|---|
| Меньше `moysklad.stock-cache.ttl` (по умолчанию 5 минут) | HIT | Отдаётся кеш, запросов в МойСклад нет |
| 5 минут и больше, последняя **полная** синхронизация была меньше 24 часов назад | Delta | `GET /report/stock/all/current?stockType=stock&changedSince=<время последнего обновления>`; изменения мёржатся в кеш |
| 24 часа и больше с последней полной синхронизации | Full | Полный отчёт без `changedSince`; кеш **заменяется** целиком |

- `changedSince` передаётся в формате `yyyy-MM-dd HH:mm:ss` в таймзоне МойСклад (`Europe/Moscow`).
- `include=zeroLines` **не передаётся** вместе с `changedSince`: Remap отклоняет такую комбинацию с `412` (код `1034`). Обнулённые остатки приходят в дельте сами.
- Если delta-запрос падает по любой причине (`412`, `400`, `5xx`, сеть), в лог пишется `Delta fetch failed, falling back to full sync`, и сразу выполняется полный отчёт, который **заменяет** снапшот целиком.
- Пороги настраиваются свойствами `moysklad.stock-cache.ttl` (по умолчанию `PT5M`) и `moysklad.stock-cache.full-sync-interval` (по умолчанию `PT24H`).
- **Принудительный полный refresh:** `?invalidate=true` или заголовок `X-Force-Refresh: true`. Они сбрасывают кеш ассортимента и остатков и загружают полный отчёт независимо от порогов.

Заголовок ответа **`X-Cache`** показывает, обращался ли запрос в МойСклад:

- `HIT` — оба снапшота (каталог и остатки) взяты из кеша, внешних вызовов не было;
- `MISS` — хотя бы один снапшот обновлялся: загрузка каталога, полный отчёт или delta.

В логах видно, что произошло с кешем:

- `Assortment cache HIT/MISS: N row(s)`;
- `Current stock cache HIT: N product(s)`;
- `Current stock cache MISS (full): N product(s)`;
- `Current stock cache MISS (delta since <instant>): N changed product(s), M product(s) in total`;
- `Delta fetch failed, falling back to full sync` — delta не удалась, выполняется полный отчёт;
- сброс кеша пишется отдельной строкой.

Остатки берутся из **`/report/stock/all/current`** (`stockType=stock`) — это фактический остаток на складе, а не накопительный отчёт.

```bash
# принудительно обновить оба кеша и посмотреть заголовок
curl -i "http://localhost:8080/api/products?invalidate=true&size=1"

# то же самое через заголовок
curl -i "http://localhost:8080/api/products?size=1" -H "X-Force-Refresh: true"
```

### GET /api/products/config

Возвращает доступные для аккаунта типы цен и группы товаров, список поддерживаемых полей и значения по умолчанию.
Использует тот же кеш ассортимента и тоже возвращает заголовок `X-Cache`; `?invalidate=true` сбрасывает кеш.

```bash
curl "http://localhost:8080/api/products/config"
```

### POST /api/availability

Проверяет, покрывает ли текущий остаток запрошенные позиции.
Использует тот же кеш остатков, что и каталог: в пределах 5 минут не обращается в МойСклад, затем подтягивает дельту. Принудительно обновить общий кеш можно запросом `GET /api/products?invalidate=true` или заголовком `X-Force-Refresh: true`.

```bash
curl -X POST "http://localhost:8080/api/availability" \
  -H "Content-Type: application/json" \
  -d '{"positions":[{"id":"<uuid-товара>","quantity":1}]}'
```

Ответ: `{"available":true,"missing":[]}`; если остатка не хватает — `available: false` и список `missing` с полями `id`, `requested`, `available`.

### POST /api/orders/validate

Проверяет позиции перед оформлением заказа, но **не создаёт заказ**.
Использует тот же кеш остатков, что и `POST /api/availability`.

```bash
curl -X POST "http://localhost:8080/api/orders/validate" \
  -H "Content-Type: application/json" \
  -d '{"positions":[{"productId":"<uuid-товара>","quantity":10}]}'
```

Если остатка хватает: `{"valid":true,"errors":[]}`.

Если не хватает — для каждой позиции возвращается ошибка:

```json
{
  "valid": false,
  "errors": [{
    "productId": "<uuid-товара>",
    "requested": 10,
    "available": 5,
    "message": "Insufficient stock for 'Товар': requested 10, available 5",
    "alternatives": [
      {"productId":"<uuid-товара>","name":"Другой товар","article":"ART-2","price":100.00,"stock":3}
    ]
  }]
}
```

Альтернативы — товары в наличии: сначала из той же группы, затем из других, не больше трёх.
Пустой список `positions` или `quantity < 1` → `400 VALIDATION_ERROR`.

### POST /api/orders

Создаёт заказ покупателя (customer order) в МойСклад. Бэкенд **stateless**: корзина хранится
у клиента или AI-агента, API получает полный список позиций. Перед созданием позиции
проверяются по текущим остаткам; при нехватке заказ не создаётся.

```bash
curl -X POST "http://localhost:8080/api/orders" \
  -H "Content-Type: application/json" \
  -d '{"positions":[{"productId":"<uuid-товара>","quantity":2}]}'
```

Ответ `201 Created`:

```json
{"id":"<uuid-заказа>","name":"00001","sum":78012.98}
```

- Остатка не хватает → `409 ORDER_VALIDATION_FAILED` с описанием недостающих позиций
  (подробности — через `POST /api/orders/validate`).
- Не заданы организация/контрагент → `500 ORDER_CONFIGURATION_ERROR`.
- Цена позиции берётся из первого типа цены витрины; без цены — `0`.
- Для создания заказа нужны `MOYSKLAD_ORDER_ORGANIZATION_ID` и `MOYSKLAD_ORDER_AGENT_ID` (см. «Конфигурация»).

### GET /api/orders/{id}

Возвращает заказ покупателя из МойСклад: номер, сумму, статус, дату создания и позиции.

```bash
curl "http://localhost:8080/api/orders/<uuid-заказа>"
```

Ответ `200 OK`:

```json
{
  "id": "<uuid-заказа>",
  "name": "003",
  "sum": 113184.00,
  "applicable": true,
  "status": "Новый",
  "created": "2026-12-11 02:44:43.463",
  "positions": [
    {"productId": "<uuid-товара>", "quantity": 2, "price": 44249.23}
  ]
}
```

- Неизвестный id → `404 ORDER_NOT_FOUND`.
- `status` — человекочитаемое имя состояния заказа; `null`, если состояние не задано.
- `created` — время создания в часовом поясе аккаунта МойСклад.

### Формат ошибок

Все ошибки возвращаются в едином виде:

```json
{
  "code": "INVALID_CATALOG_OPTION",
  "message": "Unknown sort field 'unknown'. Allowed fields: name,article,group,price,stock"
}
```

Коды: `INVALID_CATALOG_OPTION`, `INVALID_PAGINATION`, `VALIDATION_ERROR` (400), `NOT_FOUND`, `ORDER_NOT_FOUND` (404), `ORDER_VALIDATION_FAILED` (409), `INTERNAL_ERROR`, `ORDER_CONFIGURATION_ERROR` (500), `MOYSKLAD_ERROR` (502).

## Конфигурация

Основной файл — `moysklad-api/src/main/resources/application.yml`:

```yaml
spring:
  config:
    import: "optional:file:../.env[.properties]"

moysklad:
  token: ${MOYSKLAD_TOKEN}
  base-url: https://api.moysklad.ru/api/remap/1.2
  # размер страницы при чтении ассортимента (Remap: максимум 1000)
  assortment-page-size: 1000
  orders:
    # организация-продавец и контрагент-покупатель для POST /api/orders
    organization-id: ${MOYSKLAD_ORDER_ORGANIZATION_ID:}
    agent-id: ${MOYSKLAD_ORDER_AGENT_ID:}
```

Профили вынесены в отдельные файлы:

- `application-dev.yml` — `DEBUG`-логи приложения и Spring Web (активация: `SPRING_PROFILES_ACTIVE=dev`);
- `application-prod.yml` — только `WARN`/`ERROR`, Swagger и OpenAPI отключены.

Порт можно переопределить: `--server.port=8081` или `server.port` в конфиге.

## Технологии

- **Spring Boot** 4.x (Web MVC, Validation, Actuator)
- **Java** 21 LTS (Temurin) — records, switch-выражения, text blocks, streams
- **Maven** 3.9.x + Maven Wrapper
- **Apache Tomcat** (embedded)
- **springdoc-openapi** — Swagger UI
- **JUnit 5 + Mockito + AssertJ** — тесты controller/service/client/mapper слоёв
- **МойСклад Remap 1.2** — источник данных (без собственной БД)

## Документация, которую использовал

- [Spring Boot Reference Documentation](https://docs.spring.io/spring-boot/index.html)
- [Spring Web MVC](https://docs.spring.io/spring-framework/reference/web/webmvc.html)
- [Spring Initializr](https://start.spring.io/)
- [Apache Maven Documentation](https://maven.apache.org/guides/)
- [SDKMAN Usage](https://sdkman.io/usage)
- [Apache Tomcat 11](https://tomcat.apache.org/tomcat-11.0-doc/index.html)

## Отчёт по проекту

Итоговый отчёт по практике — в [REPORT.md](REPORT.md): цель, хронология спринтов, процессы
(ветки, PR, DoD), итоговый результат и ссылки на артефакты. Текущее состояние — README,
[docs/test-plan.md](docs/test-plan.md) и [docs/backlog.md](docs/backlog.md).

## Переменные окружения

Токен МойСклад хранится **только** в `.env` в корне репозитория (рядом с `README.md`); файл добавлен в `.gitignore`.
Шаблон без секретов — [.env.example](.env.example): скопируйте его в `.env` и заполните значения.

```
MOYSKLAD_TOKEN=ваш_токен_без_кавычек
```

Для `POST /api/orders` дополнительно:

```
MOYSKLAD_ORDER_ORGANIZATION_ID=uuid-организации-продавца
MOYSKLAD_ORDER_AGENT_ID=uuid-контрагента-покупателя
```

ID берутся из МойСклад: организация — `/entity/organization`, контрагент — `/entity/counterparty`.

Почему в корне: `application.yml` подключает `optional:file:../.env[.properties]`, а приложение запускается из каталога `moysklad-api`, поэтому `../.env` — это корень репозитория.

- Токен без кавычек и пробелов: `.properties`-парсер кавычки не снимает.
- Токен берётся из МойСклад → Настройки → Пользователи → Токены.
- Альтернатива на одну сессию: переменная окружения `MOYSKLAD_TOKEN`.
- Токен нельзя коммитить, логировать и вставлять в код. Проверка: `git check-ignore -v .env`.


## MCP-сервер

Отдельное приложение `mcp-server/` (Python + FastMCP) — MCP-обёртка над REST API без
бизнес-логики: инструменты каталога, остатков и заказов (`get_catalog`, `get_config`,
`check_availability`, `validate_order`, `create_order`, `get_order`). Запуск и список инструментов —
в [mcp-server/README.md](mcp-server/README.md).

Альтернативный запуск через Compose — `docker compose run --rm mcp` (подробности в
[docs/operations.md](docs/operations.md)).

## Полезные ссылки

- Репозиторий: https://github.com/DanBrosCrut/java-backend-learning
- МойСклад: https://www.moysklad.ru/
- МойСклад API: https://dev.moysklad.ru/
- Scrum Guide: https://scrumguides.org/
