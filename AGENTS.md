# AGENTS.md

## 1. Project Overview
Learning backend API for online store integration with MoySklad.
The service reads assortment from MoySklad JSON API (Remap 1.2) and exposes it via REST.
A separate Python MCP server (`mcp-server/`) wraps the same REST endpoints for AI agents.
Stack: Java 21 LTS, Spring Boot 4.x, Maven; Docker Compose for the demo stack.

## 2. Setup Commands
API commands run inside `moysklad-api/`. Maven Wrapper is bundled there (`mvnw` / `mvnw.cmd`).
- Go to the module: `cd moysklad-api`
- Build: `./mvnw clean package` (Windows: `.\mvnw.cmd clean package`)
- Run tests: `./mvnw test` (Windows: `.\mvnw.cmd test`)
- Run single test: `./mvnw test -Dtest=ClassName`
- Run app: `./mvnw spring-boot:run` (Windows: `.\mvnw.cmd spring-boot:run`)

MCP server: `cd mcp-server && pip install -r requirements.txt && python server.py`.
Full demo stack from the repo root: `docker compose up -d --build` (see `docs/operations.md`).

## 3. Architecture & Layering
- **Controllers**: Must be thin. Validate input and delegate to services. Use `HealthController` → `/health`, `ProductController` → `/api/products`, `AvailabilityController` → `/api/availability`, `OrderController` → `/api/orders`.
- **Services**: Contain all business logic. Use functional programming.
- **Clients**: Handle external HTTP calls and raw JSON parsing. `MoyskladClient` reads the catalog and stock (`/entity/assortment`, `/report/stock/all/current`); `CustomerOrderClient` creates and reads orders (`/entity/customerorder`).
- **DTOs**: Use separate records for external API (Remap) and internal API (our REST). Map between them in the service layer.
- **Database**: No database in the service — all data comes from the MoySklad API.
- **Packages**: `controller/`, `service/`, `client/`, `dto/`, `config/`, `exception/`, `mapper/`.

## 4. SRP & Spring Boot Checklist
- **One class = one responsibility**: Controllers only route (validate input, delegate to services); Services hold all business logic; Clients handle external HTTP and raw JSON; Exception handlers only handle exceptions. Never mix these concerns.
- **No error handling in controllers**: NEVER write try-catch inside a controller. Throw domain exceptions and let `@RestControllerAdvice` (`GlobalExceptionHandler`) map them to `ErrorResponse` with the correct HTTP status.
- **Specific exceptions**: Each failure mode gets its own exception (e.g., `OrderValidationFailedException`) instead of generic `RuntimeException` or null/flag returns.
- **Fallbacks only where graceful recovery is possible**: implement a fallback ONLY when the system can recover by itself (e.g., a network timeout, or delta → full stock sync). Do not over-engineer with retries, circuit breakers, or hidden fallbacks unless the task explicitly requires them.
- **Spring Boot Checklist** (apply to every change):
  - Controller: `@RestController`, thin, delegates, no business logic, no try-catch.
  - Service: `@Service`, business rules, throws specific exceptions, transactional if needed.
  - Exception handler: only `@ExceptionHandler` methods returning `ResponseEntity<ErrorResponse>`.
  - DTO: records with Jakarta validation annotations (`@NotBlank`, `@Min`, `@NotEmpty`) — validation errors become `400 VALIDATION_ERROR`.

## 5. Code Style & Java 21 Features
- **Java 21**: Use Records for DTOs, switch expressions, and text blocks.
- **Constructor Injection**: Only use constructor injection. NEVER use `@Autowired` on fields.
- **Javadoc**: Required on all public methods.
- **Streams over Loops**: Avoid traditional `for` loops for collection processing. Use `.stream().filter().map().toList()`.
- **Optional**: Return `Optional<T>` from methods that might not find a result (e.g., `findById`). Do not use `Optional` as a method parameter or class field.
- **Lambdas**: Prefer method references (`ProductView::id`) over verbose lambdas. Keep lambdas short.
- **Null Checks**: Use `Optional.ofNullable()` and `.orElseThrow()` instead of verbose `if (x != null)` blocks.

## 6. Naming Conventions
- **Speaking Names for DTOs**: 
  - Input models: end with `...Request` (e.g., `AvailabilityCheckRequest`).
  - Output models: end with `...Response` or `...View` (e.g., `ProductView`, `OrderResponse`).
  - Remap API wrappers: end with `...RemapDto` (e.g., `RemapCustomerOrderDto`); client-side Remap records are named `Remap*Dto` / `Remap*` matching the record they wrap (e.g., `RemapStockCurrentRow` for a `/report/stock/all/current` row).
- **Consistency**: PascalCase for classes/records, camelCase for methods/variables, UPPER_SNAKE_CASE for constants.

## 7. Money & Financial Calculations (BigDecimal)
- **No Floats**: NEVER use `double` or `float` for money.
- **BigDecimal**: Use `java.math.BigDecimal` for all prices, totals, and currency values.
- **String Constructor**: Always create from String (`new BigDecimal("100.50")`) to avoid floating-point errors.
- **Equality**: Compare using `.compareTo() == 0`, never `.equals()` (which checks scale).
- **Arithmetic**: Use `.add()`, `.subtract()`, `.multiply()`, `.divide()` with explicit `RoundingMode`.

## 8. Error Handling & Logging
- **Global Exception Handler**: Use `@RestControllerAdvice` for centralized error handling. Never let a raw stack trace reach the client.
- **Error Responses**: Return a structured `ErrorResponse` record with `code` and `message` fields.
- **HTTP Statuses**: Use appropriate codes (400 for validation, 404 for not found, 409 for conflict, 502 for upstream Moysklad errors).
- **Logging**: Use SLF4J (`LoggerFactory.getLogger`). NEVER use `System.out.println`. 
- **No Sensitive Data**: Never log tokens, passwords, or raw `MOYSKLAD_TOKEN` values.

## 9. Testing Standards
- **Frameworks**: Use JUnit 5 and Mockito.
- **Mocking**: Mock external dependencies (e.g., `MoyskladClient`, `CustomerOrderClient`) using `@Mock` and constructor injection.
- **Coverage**: Always write tests for happy paths AND edge cases (e.g., empty lists, missing products, insufficient stock).
- **Naming**: Test methods must be descriptive, e.g., `shouldReturnAvailableTrue_whenStockIsSufficient()`.

## 10. API Documentation (Swagger)
- **Annotations**: Every new controller and endpoint MUST have `@Tag` (class level) and `@Operation` (method level) with a clear `summary` and `description`.
- **DTO Schemas**: Use `@Schema(description = "...")` on record fields to document their meaning for the API client.

## 11. MCP Usage (GitHub)
- **Creating PRs**: Use the GitHub MCP tool when it is configured; otherwise use the `gh` CLI (the repo history was created with `gh`).
- **Checking Issues**: Read the Issue description and Acceptance Criteria before starting work.
- **Review comments**: If asked to fix a review, read the PR comments via MCP.

## 12. Git Workflow (Strict)
- **One task = one branch = one PR**: NEVER commit multiple unrelated tasks into a single branch. Always create a new branch for each task from `main`.
- **Branch names**: `feature/`, `fix/`, `docs/`, `chore/`. No ambiguous names.
- **Commit format**: Conventional Commits (`feat:`, `fix:`, `docs:`, `refactor:`).
- **Commit granularity**: Commits should be small and atomic (one logical change per commit).
- **Issue linking**: Every commit must reference an Issue in the body: `Refs: #<number>`.
- **Pull Requests**: PR descriptions MUST include: What was done, How to test (curl commands), and `Closes #<issue-number>` (if applicable).
- **Pre-commit**: Run `mvn test` before committing.
- **Cherry-picking**: If you accidentally committed to the wrong branch, use `git cherry-pick <hash>` to move it; never use destructive commands.

## 13. CRITICAL SECURITY RULES
### FORBIDDEN
- NEVER commit files: `.env`, `*.env`, `application-secrets.*`
- NEVER print token values in chat, logs, or comments
- NEVER write tokens to `.properties`, `.yml`, `.java`, or any tracked file
- NEVER `git add .` without checking `git status` first
- NEVER `git push --force` to `main` or shared branches
- Do not modify `AGENTS.md` without user confirmation (write-protected)

### REQUIRED
- ALWAYS use `.env` for secrets (it's in `.gitignore`)
- ALWAYS keep `.env.example` placeholder-only and commit it
- ALWAYS verify `git status` before every commit
- ALWAYS check if a file is in `.gitignore` before writing secrets
- ALWAYS use `Closes #N` in PR descriptions, not commit messages

### IF A SECRET IS COMMITTED
1. STOP immediately
2. Do NOT push
3. Notify the user
4. The token must be revoked and recreated

## 14. Documentation Links
- MoySklad Remap 1.2: https://dev.moysklad.ru/doc/api/remap/1.2/
- Product vision: `docs/vision.md`
- Test plan: `docs/test-plan.md`
- Backlog: `docs/backlog.md`
- Operations: `docs/operations.md`
- MCP server: `mcp-server/README.md`
- Final report: `REPORT.md`
