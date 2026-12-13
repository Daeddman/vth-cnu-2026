# POST /api/v1/matches/submit - Activity Diagram

Діаграма діяльності з доріжками (Swim Lanes) для подачі результату матчу. Лабораторна 2, завдання 1.1.

Доріжки: Frontend SPA (Client), match-analytics-service, roster-service, rank-calculator-service, analytics_db.

![Activity diagram](01-matches-submit.png)

## Код діаграми (PlantUML)

```plantuml
@startuml
title POST /api/v1/matches/submit

|Frontend SPA (Client)|
start
:Заповнити форму матчу,
взяти URL з _links.submit_match;
:POST /api/v1/matches/submit
Authorization: Bearer JWT;

|match-analytics-service|
if (Є заголовок з Bearer токеном?) then ([ні])
  |Frontend SPA (Client)|
  :401 Unauthorized:
  показати помилку;
  stop
else ([так])
endif

|match-analytics-service|
if (Дані матчу валідні?) then ([ні])
  |Frontend SPA (Client)|
  :400 Bad Request:
  показати помилку;
  stop
else ([так])
endif

|match-analytics-service|
:REST: GET /api/v1/rosters/{id};
|roster-service|
:Перевірити токен,
повернути ростер зі статусом;

|match-analytics-service|
if (Статус ростера?) then ([ARCHIVED])
  |Frontend SPA (Client)|
  :409 Conflict:
  матч вже подано;
  stop
elseif () then ([DRAFT / не знайдено / токен відхилено])
  |Frontend SPA (Client)|
  :400 Bad Request:
  показати помилку;
  stop
else ([LOCKED])
endif

|match-analytics-service|
:REST: POST /internal/v1/calculate-rating;
|rank-calculator-service|
:Порахувати deltaRR і tierStatus;

|match-analytics-service|
:REST: POST /api/v1/rosters/{id}/archive;
|roster-service|
:Архівувати ростер
LOCKED -> ARCHIVED;

|match-analytics-service|
if (Ростер заархівовано?) then ([ні, вже ARCHIVED])
  |Frontend SPA (Client)|
  :409 Conflict:
  матч вже подано;
  stop
elseif () then ([ні, інша помилка])
  |Frontend SPA (Client)|
  :400 Bad Request:
  показати помилку;
  stop
else ([так])
endif

|match-analytics-service|
:SQL: INSERT matches, match_players;
|analytics_db|
:Записати матч
однією транзакцією;

|match-analytics-service|
if (Матч збережено?) then ([ні, збій БД])
  :REST: POST /api/v1/rosters/{id}/unarchive
  (компенсаційний відкат);
  |roster-service|
  :Розархівувати ростер
  ARCHIVED -> DRAFT;
  |Frontend SPA (Client)|
  :500 Internal Server Error:
  показати помилку;
  stop
else ([так])
endif

|Frontend SPA (Client)|
:200 OK: показати зміну рейтингу,
Re-GET ростера (статус ARCHIVED);
stop
@enduml
```

## REST-виклики між компонентами

| Хто | Кого | Запит | Навіщо |
|---|---|---|---|
| Frontend | match-analytics-service | `POST /api/v1/matches/submit` | подати результат матчу |
| match-analytics-service | roster-service | `GET /api/v1/rosters/{id}` | дізнатись статус ростера |
| match-analytics-service | rank-calculator-service | `POST /internal/v1/calculate-rating` | порахувати зміну рейтингу |
| match-analytics-service | roster-service | `POST /api/v1/rosters/{id}/archive` | заархівувати ростер, щоб не подали другий матч |
| match-analytics-service | roster-service | `POST /api/v1/rosters/{id}/unarchive` | компенсація, якщо матч не зберігся в БД |

## Розгалуження

| Умова | Результат |
|---|---|
| немає заголовка `Authorization: Bearer ...` | 401 Unauthorized |
| невалідні дані матчу (наприклад roundMargin не від 1 до 13) | 400 Bad Request |
| ростер у статусі ARCHIVED | 409 Conflict |
| ростер у статусі DRAFT, ростер не знайдено або roster-service відхилив токен | 400 Bad Request |
| ростер у статусі LOCKED | сценарій продовжується |
| архівація повернула 409 (хтось подав матч раніше) | 409 Conflict |
| не вдалося зберегти матч в analytics_db | unarchive ростера і 500 Internal Server Error |
| все пройшло | 200 OK з matchId, deltaRR, tierStatus |

## Примітки

- Ростер архівується до запису в БД. Якщо запис не вдався, match-analytics-service викликає unarchive, і ростер повертається в DRAFT. Це компенсаційна дія замість розподіленої транзакції.
- 403 Forbidden у цьому сценарії зараз не повертається. match-analytics-service перевіряє тільки наявність Bearer токена (401). Сам токен перевіряє roster-service: якщо він невалідний, roster-service відповідає 401, а match-analytics-service віддає клієнту 400 (не вдалося перевірити ростер).
- Діаграма відповідає коду в `MatchController` і `MatchApplicationService`.
