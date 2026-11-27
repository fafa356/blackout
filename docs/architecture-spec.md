# Architecture Spec — графіки відключень (Волинь)

Версія: 1.0 · Дата: 20.11.2026
Пов'язані документи: `docs/mvp-volyn-outages.md`, `docs/stress-ux-ui-spec.md` (v4.0)

Технічний стандарт для реалізації. Обсяг — **суворо MVP**: один регіон, два оператори,
один екран, один віджет, офлайн-кеш, локальні нагадування.

---

## 1. Вихідні рішення та припущення

### 1.1 Що вже затверджено в попередніх документах

| Рішення | Джерело |
|---|---|
| Клієнт не ходить на upstream напряму; дані нормалізує бекенд-полер → статичний JSON на CDN | `mvp-volyn-outages.md` §2 |
| Першоджерело — `api-voe-poweron.inneti.net/api`; графік черг там **PNG**, на завтра може бути порожньо | `mvp-volyn-outages.md` §1 |
| У Волині **два оператори** (Волиньобленерго, Укрзалізниця), в обох черги `1.1 … 6.2` | `mvp-volyn-outages.md` §1 |
| Час — `Europe/Kyiv`; інтервали зберігаємо як хвилини доби, не UTC-інстанти | `mvp-volyn-outages.md` §2 |
| UI й віджет завжди читають локальний кеш; «Оновлено» видиме завжди | `stress-ux-ui-spec.md` §2, §7 |
| Стан інтервалу — повне речення (`Ще не почалося`, `Триває зараз`, …) | `stress-ux-ui-spec.md` §4 |

### 1.2 Припущення, що треба перевірити перед кодом

- **[припущення]** Публічний JSON-контракт бекенду доступний за простим HTTPS URL без авторизації.
- **[припущення]** CDN повертає `Cache-Control: no-store` або короткий TTL, щоб клієнт не
  отримував застарілу відповідь з проміжного кешу.
- **[припущення]** `targetSdk 35`, `minSdk 26`; точні версії зафіксувати у version catalog
  на старті реалізації.
- **[припущення]** Для Android-застосунку не потрібен FCM у MVP: зміни графіка виявляє
  локальна синхронізація + порівняння хешу.

> **Важливо:** обидва оператори мають черги `1.1`, `1.2` тощо. Ідентифікатор черги
> **завжди складений**: `operatorId + ":" + code`, наприклад `volynoblenergo:1.1`.
> Використання самого `1.1` як первинного ключа призведе до колізій.

---

## 2. Системна архітектура

### 2.1 Загальна схема

```
[Офіційні джерела]
  api-voe-poweron: /options?option_key=pw_gpv_image_today|tomorrow
                   /pw_accident_planeds, /pw_cities, /pw_streets
  (еталон) alerts.energy — структуровані інтервали
            │
            ▼
┌───────────────────────────────────────────┐
│  INGEST WORKER (Go або Python, окремий    │
│  деплой, НЕ частина Android-проєкту)      │
│  • poll 5–10 хв удень / 15 хв уночі       │
│  • структуровані дані → PNG (fallback)    │
│  • normalize → validate → diff            │
│  • raw snapshot (imageUrl, timestamp)     │
└────────────────────┬──────────────────────┘
                     │ atomic publish
                     ▼
        ┌────────────────────────────┐
        │  STABLE JSON (CDN)         │
        │  schemaVersion + schedules │
        │  + operators + queues      │
        └────────────┬───────────────┘
                     │ HTTPS, strict timeouts
                     ▼
┌──────────────────────────────────────────────────────────┐
│ ANDROID APP (один модуль :app, Clean Architecture)       │
│                                                          │
│  data/remote  →  DTO → mapper (defensive validation)     │
│        │                                                 │
│        ▼                                                 │
│  data/local (Room + DataStore)  ◄── ЄДИНЕ джерело істини │
│        │ Flow<...>                                       │
│        ├──────────────► domain/ (/models, /usecase)       │
│        │                       │                         │
│        │          ┌────────────┴────────────┐            │
│        ▼          ▼                         ▼            │
│   ui/ (Compose)  worker/ (WorkManager)  widget/ (Glance)│
│   HomeScreen     SyncWorker            OutageWidget     │
│                  AlarmScheduler        WidgetUpdater    │
│                  BootReceiver                          │
└──────────────────────────────────────────────────────────┘
```

### 2.2 Правило єдиного джерела істини

- **UI й віджет ніколи не викликають мережу напряму.** Вони спостерігають `Flow` з Room.
- Мережевий шар **пише тільки в Room**. Помилка мережі = оновлення `sync_meta`,
  а не очищення даних.
- Усі похідні значення (стан, таймер, речення, тривалість, «Оновлено») рахує
  **доменний use case**, а не Compose і не Glance окремо. Це гарантує, що текст на
  екрані й у віджеті ідентичний.
- `HomeUiState` — єдина модель стану екрана; widget має власний `WidgetState`,
  але будується з того самого use case.

### 2.3 Потік даних крок за кроком

1. `SyncWorker` (або ручне «Оновити») → `ScheduleRepository.sync()`.
2. `RemoteDataSource.fetchFeed()` → DTO з таймаутами; перевірка `schemaVersion`.
3. `FeedMapper` → валідація: діапазон хвилин `0..1440`, `start < end`, сортування,
   дедуплікація, відкидання невідомих `kind` з fallback.
4. `ScheduleRepository` у транзакції Room: upsert розкладів + интервалів + `sync_meta`.
   При помилці парсингу **старі дані не видаляються**.
5. Після успішного запису:
   - `AlarmScheduler.reschedule()` — перерахувати всі локальні будильники;
   - `WidgetUpdater.update()` — оновити Glance-віджет;
   - якщо хеш розкладу змінився — `ScheduleChangeNotifier` (сповіщення «Графік змінено»).
6. UI отримує новий `Flow` і перераховує `HomeUiState`.

---

## 3. Моделі даних

### 3.1 Доменні моделі (`domain/model`)

```kotlin
enum class OperatorId { VOLYNOBLENERGO, UKRZALIZNYTSIA }

data class Queue(
    val id: String,              // "volynoblenergo:1.1" — складений ключ!
    val operator: OperatorId,
    val code: String,            // "1.1"
    val localityName: String,    // "Луцьк" — для шапки екрана
)

enum class IntervalKind { PLANNED, POSSIBLE_FIRST_HALF, POSSIBLE_SECOND_HALF, EMERGENCY }

data class OutageInterval(
    val startMinuteOfDay: Int,   // 0..1439
    val endMinuteOfDay: Int,     // 1..1440, 1440 == "24:00"
    val kind: IntervalKind,
)

enum class DayStatus { PUBLISHED, NOT_PUBLISHED, STALE, SOURCE_ERROR }

data class DaySchedule(
    val day: LocalDate,          // Kyiv-local date
    val queueId: String,
    val status: DayStatus,
    val sourceUpdatedAt: Instant?,
    val fetchedAt: Instant,
    val sourceName: String,
    val imageUrl: String?,       // якщо першоджерело — PNG
    val intervals: List<OutageInterval>,
)

enum class SourceStatus { OK, TIMEOUT, HTTP_503, PARSE_ERROR, EMPTY_PAYLOAD }

data class SyncMeta(
    val lastFetchedAt: Instant?,
    val lastSuccessfulAt: Instant?,
    val sourceStatus: SourceStatus,
    val consecutiveFailures: Int,
    val schemaVersion: Int?,
)
```

**Похідний стан екрана** (чиста функція, без вводу/виводу):

```kotlin
enum class PowerState {
    POWER_ON,          // СВІТЛО Є
    OUTAGE_ACTIVE,     // ВІДКЛЮЧЕННЯ ЗАРАЗ
    OUTAGE_SOON,       // ВІДКЛЮЧЕННЯ ЧЕРЕЗ 00:09
    EMERGENCY,         // АВАРІЙНЕ ВІДКЛЮЧЕННЯ
    NO_DATA,           // даних немає — НЕ "світло є"
}

data class HomeUiState(
    val queue: Queue?,
    val localityAndQueue: String,      // "Луцьк · Черга 1.1"
    val powerState: PowerState,
    val countdownMinutes: Int?,
    val today: DaySchedule?,
    val tomorrow: DaySchedule?,
    val totalDarkMinutes: Int?,
    val lastUpdatedLabel: String,      // "Оновлено 18:05 · за Києвом"
    val isStale: Boolean,
    val sourceError: SourceStatus?,
)
```

### 3.2 Правила роботи з часом (критично)

- Графік — **локальний календар**, тому інтервали зберігаються як
  `startMinuteOfDay / endMinuteOfDay` (0..1440), а не як UTC-інстанти.
- `24:00` кодується як **1440**; `00:00` — як `0`.
- Порівняння з «зараз» робиться через `LocalTime.now(ZoneId.of("Europe/Kyiv"))`
  → хвилини доби. Усі обчислення — у `Europe/Kyiv`, незалежно від часового поясу
  пристрою (користувач може бути за кордоном).
- Перетворення в реальний час для `AlarmManager` — **тільки в момент планування**:
  `LocalDate(day).atTime(minutes/60, minutes%60).atZone(Kyiv).toInstant()`.
- **DST-перехід** (`UTC+3 → UTC+2`): інтервали лишаються тими самими локальними
  хвилинами; для будильника перераховуємо інстант заново після зміни часу.
- Якщо `end < start` (захист від кривих даних) — не будуємо інтервал,
  пишемо `PARSE_ERROR` у `sync_meta` і лишаємо старий кеш.
- Опівночі: `today` стає вчорашнім, `tomorrow` — сьогоднішнім; похідний стан
  перераховується з кешу **без мережі**, потім запускається планова синхронізація.

### 3.3 Room — сутності

| Таблиця | Поля | Примітка |
|---|---|---|
| `operators` | `id TEXT PK`, `name TEXT`, `sortOrder INT` | два записи |
| `queues` | `id TEXT PK`, `operatorId TEXT FK`, `code TEXT`, `localityName TEXT` | `id` складений |
| `days` | `day TEXT PK` (ISO), `queueId TEXT FK`, `status TEXT`, `sourceUpdatedAt INT?`, `fetchedAt INT`, `sourceName TEXT`, `imageUrl TEXT?`, `hash TEXT` | PK — (`day`, `queueId`) у реальній схемі |
| `intervals` | `id INTEGER PK auto`, `dayKey TEXT FK`, `queueId TEXT`, `startMin INT`, `endMin INT`, `kind TEXT` | індекс за (`dayKey`, `queueId`) |
| `sync_meta` | `key TEXT PK`, `value` (окремі колонки: `lastFetchedAt`, `lastSuccessfulAt`, `sourceStatus`, `consecutiveFailures`, `schemaVersion`) | одна стрічка `singleton` |
| `fetch_snapshots` | `id INTEGER PK`, `sourceName TEXT`, `imageUrl TEXT?`, `rawHash TEXT`, `fetchedAt INT` | для аудиту/diff, обмежити останніми 50 |

DAO (мінімум):

```kotlin
@Dao interface ScheduleDao {
    fun observeToday(queueId: String, day: LocalDate): Flow<DaySchedule?>
    fun observeTomorrow(queueId: String, day: LocalDate): Flow<DaySchedule?>
    fun observeSyncMeta(): Flow<SyncMeta>
    @Transaction suspend fun replaceDay(schedule: DaySchedule, intervals: List<OutageInterval>)
    suspend fun allActiveSchedules(fromDay: LocalDate): List<DaySchedule>
    suspend fun lastSnapshot(): FetchSnapshot?
}
```

> `replaceDay` виконує **delete+insert у межах однієї транзакції** й ніколи не
> видаляє сусідні дні. Порожній `tomorrow` (`NOT_PUBLISHED`) зберігається як
> окремий рядок — це нормальний стан, а не відсутність запису.

### 3.4 DataStore keys

| Ключ | Тип | Призначення |
|---|---|---|
| `onboarding_done` | Boolean | чи показувати вибір оператора/черги |
| `selected_operator_id` | String | `volynoblenergo` / `ukrzaliznytsia` |
| `selected_queue_id` | String | складений `operator:code` |
| `selected_locality` | String | «Луцьк» — для шапки |
| `notify_offset_minutes` | Int | 15 / 30 (за замовчуванням 30) |
| `notify_on_change` | Boolean | сповіщення про зміну графіка |
| `theme_mode` | String | `SYSTEM` / `DARK` / `LIGHT` (дефолт `DARK`) |

---

## 4. Мережевий контракт і захист від збоїв

### 4.1 JSON-контракт (спрощений, узгоджений з MVP)

```json
{
  "schemaVersion": 1,
  "region": "volyn",
  "generatedAt": "2026-11-20T15:35:00Z",
  "operators": [
    { "id": "volynoblenergo", "name": "ПрАТ «Волиньобленерго»" },
    { "id": "ukrzaliznytsia", "name": "АТ «Укрзалізниця»" }
  ],
  "queues": [
    { "id": "volynoblenergo:1.1", "operatorId": "volynoblenergo",
      "code": "1.1", "localityName": "Луцьк" }
  ],
  "schedules": [
    {
      "day": "2026-11-20",
      "queueId": "volynoblenergo:1.1",
      "status": "published",
      "timezone": "Europe/Kyiv",
      "sourceUpdatedAt": "2026-11-20T15:05:00Z",
      "sourceName": "api-voe-poweron",
      "imageUrl": "https://api-voe-poweron.inneti.net/media/...GPV.png",
      "intervals": [
        { "startMin": 570, "endMin": 810, "kind": "planned" },
        { "startMin": 1230, "endMin": 1440, "kind": "planned" }
      ]
    }
  ]
}
```

`status`: `published | not_published | stale | source_error`.
`kind`: `planned | possible_first_half | possible_second_half | emergency`.

### 4.2 Таблиця відмов

| Ситуація | Поведінка клієнта |
|---|---|
| Таймаут з'єднання (connect 5s / request 10s) | 3 повтори з експоненційним backoff; старий кеш лишається; `sourceStatus=TIMEOUT` |
| HTTP `503` / `5xx` | Te саме; у UI «Не вдалося оновити. Показано останній відомий графік.» |
| Порожній `schedules` | **Не очищувати Room**; `EMPTY_PAYLOAD`; показати останній графік із бейджем |
| Невідомий `schemaVersion` | Відхилити відповідь цілком, `PARSE_ERROR`, лишити кеш |
| Невідомий `kind` | Fallback до `PLANNED` + лог; не падати |
| Хвилини поза `0..1440` / `end <= start` | Відкинути цей інтервал; якщо всі інтервали хибні — `PARSE_ERROR`, кеш лишається |
| Помилка парсингу | Старі дані **не перезаписуються** взагалі |
| Даних немає (no queue / not published) | `NO_DATA` / «Графік ще не опубліковано»; **ніколи** «Світло є» |

---

## 5. Фонова синхронізація та нагадування

### 5.1 WorkManager

- `PeriodicWorkRequest`, **interval 15 хв** (мінімум, який гарантує WorkManager),
  унікальна назва `schedule_sync`, політика `REPLACE`.
- Constraints: лише `NetworkType.CONNECTED`.
  **НЕ додавати `requiresBatteryNotLow()`** — під час відключень акумулятор часто
  низький, і саме тоді дані потрібні найбільше.
- Backoff: `EXPONENTIAL`, 30 s, до 3 спроб; після 3 — тихо чекати наступного періоду.
- Ручне «Оновити» → `OneTimeWorkRequest` з `setExpedited(IMMEDIATE)` (з урахуванням
  квоти system).
- Пік уваги (за MVP): до 10:00 та 17:00–21:00 за Kyiv — у ці вікна можна
  додати додатковий `OneTimeWorkRequest` після отримання сповіщення про зміну.
- Doze/батарея: WorkManager сам переживає перезавантаження; не тримати
  foreground service і не блокувати сон — синхронізація коротка й рідка.

### 5.2 AlarmManager (локальні нагадування без інтернету)

- Плануємо **на основі вже збереженого розкладу**, тому нагадування працює,
  навіть якщо згодом зник зв'язок.
- Типи:
  1. `pre_outage` — за `notify_offset_minutes` (15/30) до початку інтервалу.
  2. `power_back` — на момент закінчення інтервалу (опційно, за замовчуванням увімкнено).
  3. `schedule_changed` — не alarm, а звичайне сповіщення зі Worker після diff.
- API: `setAlarmClock()` для критичного `pre_outage` (гарантований точний час,
  поважає Doze), `setExactAndAllowWhileIdle()` для `power_back`.
- PendingIntent: `FLAG_IMMUTABLE or FLAG_UPDATE_CURRENT`.
- Перепланування (**скасувати всі → створити заново**) відбувається щоразу, коли:
  - змінився розклад у Room;
  - змінився `selected_queue_id` або `notify_offset_minutes`;
  - прийшли `ACTION_BOOT_COMPLETED`, `ACTION_TIME_CHANGED`, `ACTION_TIMEZONE_CHANGED`,
    `ACTION_MY_PACKAGE_REPLACED`.
- На Android 13+ (API 33+) ресивери реєструються з явним прапорцем
  `RECEIVER_EXPORTED` / `RECEIVER_NOT_EXPORTED`.
- Дедуплікація: не ставити повторне сповіщення, якщо попереднє для того самого
  `(queueId, intervalStart)` уже спрацювало — зберігати `lastFiredKey` у DataStore.

### 5.3 Сповіщення та deep link

- Канали: `outage_alerts` (IMPORTANCE_HIGH, звук, heads-up),
  `schedule_news` (IMPORTANCE_DEFAULT).
- Тіло згідно з UX v4: `Луцьк · Черга 1.1 · з 20:30 до 24:00`.
- Тап → `outage://queue/{queueId}?day={yyyy-MM-dd}&highlightStart={min}` →
  HomeScreen з підсвіченим рядком, без повторного онбордингу.

### 5.4 Віджет (Glance)

- `OutageWidget` читає той самий `ScheduleRepository` / use case, **не робить мережі**.
- Оновлюється:
  - після успішної синхронізації (`WidgetUpdater.update()`);
  - періодичним `WorkManager` (ті самі 15 хв) — для перерахунку таймера.
- Таймер у віджеті — **перераховане значення на момент оновлення**, не живий
  тік; це припущення, прийнятне для MVP (годинник у статусбарі завжди точний).
- Якщо даних немає — «Оберіть місто і чергу» / «Графік ще не опубліковано».
- Один і той самий текст формується в домені для екрана й віджета.

---

## 6. Структура проєкту та збірка

### 6.1 Package layout (один Gradle-модуль `:app`)

```
app/src/main/java/ua/outage/volyn/
├── MainActivity.kt
├── VolynOutageApp.kt              # Hilt Application
├── ui/
│   ├── home/        HomeScreen.kt, HomeViewModel.kt, HomeUiState.kt
│   ├── onboarding/  OperatorPicker.kt, QueuePicker.kt, AddressSearch.kt
│   └── theme/       Theme.kt, Color.kt, Type.kt
├── domain/
│   ├── model/       Queue.kt, DaySchedule.kt, OutageInterval.kt, SyncMeta.kt
│   ├── usecase/     ObserveHomeState.kt, DerivePowerState.kt, FormatScheduleText.kt
│   └── repository/  ScheduleRepository.kt, SettingsRepository.kt
├── data/
│   ├── remote/      OutageApi.kt, FeedDto.kt, FeedMapper.kt
│   ├── local/       AppDatabase.kt, dao/, entity/, mapper/
│   └── repository/  ScheduleRepositoryImpl.kt, SettingsRepositoryImpl.kt
├── worker/
│   ├── SyncWorker.kt
│   ├── AlarmScheduler.kt
│   ├── BootReceiver.kt
│   └── ScheduleChangeNotifier.kt
├── widget/
│   ├── OutageWidget.kt
│   ├── WidgetStateMapper.kt
│   └── WidgetUpdater.kt
└── di/              AppModule.kt, DatabaseModule.kt
```

Окремий деплой (не модуль Android-проєкту): `ingest/` — Go або Python poller,
який формує JSON §4.1. Тримати його в тому ж репозиторії окремою текою допустимо,
але в Gradle його не додавати.

### 6.2 Залежності (версії — у `gradle/libs.versions.toml`)

| Призначення | Залежність |
|---|---|
| UI | Compose BOM, `material3`, `activity-compose`, `navigation-compose` |
| Віджет | `androidx.glance:glance-appwidget`, `glance-material3` |
| Фон | `androidx.work:work-runtime-ktx` |
| БД | `room-runtime`, `room-ktx`, `room-compiler` (KSP) |
| Налаштування | `androidx.datastore:datastore-preferences` |
| Мережа | `ktor-client-core`, `ktor-client-okhttp`, `ktor-client-serialization`, `kotlinx-serialization-json` |
| Час | `kotlinx-datetime` |
| DI | `hilt-android`, `hilt-compiler` (KSP) |
| Асинхронність | `kotlinx-coroutines-android`, `kotlinx-coroutines-core` |

Стратегія версій: **BOM для Compose**, фіксовані версії решти в version catalog,
оновлення — один раз на спринт. Не додавати аналітику, crash-SDK і рекламу в MVP.

### 6.3 Порядок реалізації (фази)

| Фаза | Що робиться | Критерій готовності |
|---|---|---|
| **0. Контракт** | Зафіксувати JSON §4.1, зробити fixture з реальними даними 20.11 | Фікстура проходить валідацію |
| **1. Data/Cache** | Room, DataStore, mapper, defensive validation, інтеграційний тест БД | Парсинг фікстури → коректні рядки |
| **2. Domain** | `DerivePowerState`, `FormatScheduleText`, `ObserveHomeState` | Юніт-тести: день/ніч, `24:00`, DST, `not_published` |
| **3. Main Screen** | Compose HomeScreen за `stress-ux-ui-spec.md` v4 | Екран читається з кешу, працює офлайн |
| **4. Background** | `SyncWorker`, `AlarmScheduler`, сповіщення, boot-ресивер | Аларм спрацьовує з вимкненим інтернетом |
| **5. Widget** | Glance 2×1 / 4×2 + `WidgetUpdater` | Віджет показує той самий текст, що й екран |
| **6. Ingest** | Poller, нормалізація, diff, публікація JSON | Стабільний JSON для клієнта |

---

## 7. Тестування (обов'язковий мінімум)

- `DerivePowerStateTest`: `POWER_ON`, `OUTAGE_SOON` (межа 30 хв), `OUTAGE_ACTIVE`,
  `EMERGENCY`, `NO_DATA`, `stale`.
- `IntervalNormalizationTest`: `24:00 → 1440`, `00:00 → 0`, сортування, дедуплікація,
  відкидання `end <= start`, невідомий `kind`.
- `MidnightRolloverTest`: опівночі без мережі — `today/tomorrow` і стан перерахувались
  з кешу; дата «завтра» коректна.
- `DstTransitionTest`: інтервал `02:00–03:00` у день переходу — локальні хвилини
  не змінились, інстант будильника перераховано.
- `RepositoryFailureTest`: `503`, таймаут, порожній payload, битий JSON → Room не
  очищується, `sourceStatus` виставлено вірно.
- Інструментальний тест Room + Glance-preview для двох станів віджета.

---

## 8. Що свідомо НЕ входить у цю архітектуру

Мікросервіси, FCM/push у MVP, Telegram-парсер, OCR у клієнті, краудсорс, карти,
аналітика, мультирегіон, багатомодульний Gradle, foreground service, постійний
поллінг на пристрої. Усе це — v1.1+ або окремі проєкти.

---

## 9. Відкриті питання перед Фазою 0

- [x] URL підтверджено (Ітерація 5): `https://svitlo-proxy.svitlo-proxy.workers.dev`
      (структурований JSON, 30-хв слоти; `1` = світло є, `2` = відключення).
      Офіційний API `api-voe-poweron.inneti.net/api` публікує графік черг лише PNG,
      тому як першоджерело використовується цей structured proxy.
- [ ] Перевірити, чи є в `/pw_accident_planeds` структуровані години (тоді OCR не потрібен).
- [ ] Узгодити умови використання даних alerts.energy як еталона.
- [ ] Перевірити поведінку `api-voe-poweron` при `503` у вечірній пік.
- [ ] Зафіксувати точні версії SDK у version catalog.
