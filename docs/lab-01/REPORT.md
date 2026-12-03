# Лабораторна 1 - звіт

Робив на Windows 11. Повний вивід curl лежить в curl-output.txt.

## 1.1 Середовище

```
git --version ; java -version ; node -v ; npm -v ; curl.exe -V ; make --version ; fd --version ; rg --version
```

```
git version 2.56.1.windows.1
openjdk version "25.0.5.1" 2026-11-17 LTS
OpenJDK Runtime Environment Temurin-25.0.5.1+2 (build 25.0.5.1+2-LTS)
OpenJDK 64-Bit Server VM Temurin-25.0.5.1+2 (build 25.0.5.1+2-LTS, mixed mode, sharing)
v24.13.0
11.6.2
curl 8.22.0 (Windows) libcurl/8.22.0 Schannel zlib/1.3.2 WinIDN WinLDAP
GNU Make 4.4.1
fd 10.5.0
ripgrep 16.0.0 (rev 669cb4c755)
```

## 1.2

### Крок 01. Запуск

Форк: https://github.com/Daeddman/vth-cnu-2026, гілка lab-01/setup

make run-... в PowerShell в мене не запустився, тому запускав через gradlew.bat, кожен сервіс в окремому терміналі:

```
docker compose up -d
$env:JDBC_DATABASE_URL='jdbc:postgresql://localhost:5434/roster_db'; .\gradlew.bat :roster-service:run
.\gradlew.bat :match-analytics-service:run
.\gradlew.bat :rank-calculator-service:run
npm --prefix frontend run dev
```

В мене на компі вже стоїть postgres на 5432, тому roster-db підняв на 5434 (docker-compose.override.yml) і передав адресу через JDBC_DATABASE_URL.

(скрін терміналів)

(скрін localhost:3000)

### Крок 02. HATEOAS

Додав агентів до 5, натиснув Lock-In.

(скрін зафіксованого складу)

_links до (DRAFT):

```json
"_links": {
  "self": {"href": "/api/v1/rosters/r-101", "method": "GET"},
  "add_agent": {"href": "/api/v1/rosters/r-101/agents", "method": "POST"},
  "remove_agent_jett": {"href": "/api/v1/rosters/r-101/agents/jett", "method": "DELETE"},
  "remove_agent_omen": {"href": "/api/v1/rosters/r-101/agents/omen", "method": "DELETE"},
  "transfer_captain": {"href": "/api/v1/rosters/r-101/captain", "method": "PUT"},
  "lock_in": {"href": "/api/v1/rosters/r-101/lock", "method": "POST"}
}
```

_links після (LOCKED):

```json
"_links": {
  "self": {"href": "/api/v1/rosters/r-101", "method": "GET"},
  "unlock": {"href": "/api/v1/rosters/r-101/unlock", "method": "POST"},
  "submit_match": {"href": "http://localhost:8081/api/v1/matches/submit", "method": "POST"}
}
```

Посилання на редагування зникли, бо в LOCKED склад міняти вже не можна. Сервер віддає в _links тільки ті дії, які зараз дозволені (це робить toHalResponse в RosterController, дивиться на статус). Фронт малює кнопки по цих посиланнях, тому кнопки додати/видалити теж пропали. Залишились unlock і submit_match.

### Крок 03. Реверс-інжиніринг

Контексти:

- Roster (roster-service, 8080) - склад команди і його стани DRAFT -> LOCKED -> ARCHIVED, своя база roster_db
- Match Analytics (match-analytics-service, 8081) - приймає результат матчу, зберігає історію, своя база analytics_db
- Rank Calculator (rank-calculator-service, 8082) - тільки рахує рейтинг, бази немає

Між собою спілкуються по REST, в чужу базу ніхто не лізе.

Діаграма:

```mermaid
sequenceDiagram
    actor U as Капітан
    participant MA as Match Analytics
    participant R as Roster Service
    participant RC as Rank Calculator
    participant DB as analytics_db

    U->>MA: POST /api/v1/matches/submit
    MA->>R: GET /api/v1/rosters/r-101
    R-->>MA: status LOCKED
    MA->>RC: POST /internal/v1/calculate-rating
    RC-->>MA: deltaRR, tierStatus
    MA->>R: POST /api/v1/rosters/r-101/archive
    R-->>MA: 204
    MA->>DB: insert matches, match_players
    MA-->>U: 200 matchId, deltaRR, tierStatus
    Note over MA,R: якщо запис в БД впав, викликається unarchive
```

(скрін діаграми)

Хто що робить:

- Match Analytics керує всім сценарієм: перевіряє ростер, викликає інші сервіси, зберігає матч
- Roster Service каже в якому статусі ростер і потім архівує його, щоб на один склад не подали два матчі
- Rank Calculator по статистиці рахує дельту рейтингу

## Крок 04. Інваріанти

Слав запити напряму через curl:

1. 6-й агент в DRAFT де вже 5: `409 Conflict {"code":"ROSTER_FULL","message":"Roster cannot exceed 5 members"}`
2. додати агента в LOCKED: `409 Conflict {"code":"ROSTER_NOT_IN_DRAFT","message":"Cannot add agent when roster status is LOCKED"}`
3. видалити агента з LOCKED: `409 Conflict {"code":"ROSTER_NOT_IN_DRAFT","message":"Cannot remove agent when roster status is LOCKED"}`

Агрегат - Roster.java (domain/model), перевірки в addAgent, removeMemberByAgent, ensureDraftState. Обробник - handleDomainError в RosterController, він по коду з DomainException вибирає статус.

Спочатку на ROSTER_FULL і ROSTER_NOT_IN_DRAFT приходив 400, а не 409, бо в обробнику для них не було окремої гілки. Додав їх в handleDomainError, тепер 409. Написав на це тести (RosterInvariantsTest, RosterInvariantsHttpTest).

## Крок 05. Рефакторинг Match Analytics

Було: все в MatchController - і SQL, і виклики rank/roster сервісів.

Зробив як в roster-service:

- domain/model - Match, MatchId, MatchResult, PlayerStats, RatingChange, RosterSnapshot, MatchHistoryEntry
- domain/repository - MatchRepository
- domain/exception - DomainException
- application - MatchApplicationService, SubmitMatchCommand, MatchSubmissionException
- infrastructure/persistence - JdbiMatchRepository (весь SQL тут)
- infrastructure/rest - MatchController (перевіряє токен, мапить DTO і викликає сервіс)

Перевірки в Match: roster/player/map не пусті, roundMargin від 1 до 13, статистика не від'ємна. Окремих інтерфейсів для клієнтів не робив, бо реалізація одна.

Перевірка:

- в контролері немає Jdbi і клієнтів: `rg "Jdbi|rankClient|rosterClient" match-analytics-service/src/main/java/ua/cdu/edu/fotius/fspm/valorant/analytics/infrastructure/rest` нічого не знаходить
- `curl.exe -i http://localhost:8081/api/v1/matches/history/p-001` -> 200 OK
- подав матч: `{"matchId":"6bbc3780-...","deltaRR":20,"tierStatus":"MAINTAINED"}`, r-101 став ARCHIVED, матч є в історії
- другий раз для того ж ростера -> 409
- API не міняв, старий MatchControllerTest проходить

## Тести

`.\gradlew.bat test` - всі 85 пройшли.

Додав:

- MatchAggregateTest - домен
- MatchApplicationServiceTest - сервіс з моками (порядок викликів, що буде якщо архівація або БД впала)
- JdbiMatchRepositoryTest - репозиторій на справжній базі
- 2 тести в MatchControllerTest
- RosterInvariantsTest, RosterInvariantsHttpTest - для кроку 04
