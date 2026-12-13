# Health ендпоінти

Лабораторна 2, завдання 1.4.

## Що зроблено

У кожному сервісі є `GET /api/v1/health`, токен для нього не потрібен.

| Сервіс | Порт | Відповідь |
|---|---|---|
| roster-service | 8080 | `{"status":"UP","service":"roster-service","database":"UP"}` |
| match-analytics-service | 8081 | `{"status":"UP","service":"match-analytics-service","database":"UP"}` |
| rank-calculator-service | 8082 | `{"status":"UP","service":"rank-calculator-service"}` |

Сервіси з базою виконують `SELECT 1` (клас `DatabaseHealth`). Якщо база не відповідає, повертається 503 і `"status":"DOWN"`.

У roster-service всі шляхи `/api/v1/**` закриті фільтром `JwtAuthenticationFilter`, тому `/api/v1/health` додано у виключення разом з логіном.

Контракт описано в `open-api/openapi.yaml` (шлях `/api/v1/health`, схема `HealthResponse`).

## Перевірка локально

```
curl -i http://localhost:8080/api/v1/health
curl -i http://localhost:8081/api/v1/health
curl -i http://localhost:8082/api/v1/health
```

Тести: `HealthControllerTest` у кожному сервісі.

## Чому старий код працював у хмарі, але не локально

Фронтенд у `prewarmCloudServices()` викликав `${ROSTER_SERVICE}/health` і `${ANALYTICS_SERVICE}/health`. Такого ендпоінта в сервісах не було, тому на цей запит завжди приходив 404.

У хмарі це все одно давало результат. Cloud Run з `min-instances=0` зупиняє контейнер, коли немає запитів, і піднімає його на будь-який вхідний запит. Тобто контейнер прокидався навіть від запиту, який закінчується 404. Відповідь фронтенду не потрібна, помилка ховається через `.catch(() => {})`. Виходить, що прогрів працював, хоча самого health не існувало.

Локально сервіси запущені постійно і будити нікого не треба. Тому там видно тільки сам запит, а він повертає 404 Not Found: `curl -i http://localhost:8080/health`.

Тепер ендпоінт реально існує, а фронтенд викликає правильний шлях `/api/v1/health`.
