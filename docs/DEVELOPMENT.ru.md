# Руководство разработчика AppOpsNext

[English](DEVELOPMENT.md) | [简体中文](DEVELOPMENT.zh-CN.md) | [繁體中文](DEVELOPMENT.zh-TW.md) | **Русский**

## Сборка из исходников

Требуются **JDK 17**, **Go 1.24+** и **Android SDK с установленной платформой 36**. В репозитории уже есть Gradle Wrapper. Укажите `JAVA_HOME` на JDK 17 и путь к SDK в `local.properties` (`sdk.dir`) или в переменной среды `ANDROID_HOME`.

```shell
# Необязательно: укажите путь, если Go не добавлен в PATH.
# export GO_EXECUTABLE="/absolute/path/to/go"

./gradlew :app:assembleDebug
```

Результат: `app/build/outputs/apk/debug/app-debug.apk`.
Gradle автоматически кросс-компилирует встроенный демон под Android ARM64; отдельная сборка NDK не требуется. Debug-сборка удерживает экран включённым на переднем плане и использует другую подпись, отличную от публичных релизов.

Запуск проверок, аналогичных [Android CI](../.github/workflows/ci.yml):

```shell
(cd daemon && "${GO_EXECUTABLE:-go}" test ./...)
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --no-daemon
```

### Подписанная release-сборка

Ключи публичной подписи исключены из Git. Сборка release ожидает `.signing/appopsnext-release.keystore` с алиасом `appopsnext` и переменными окружения `APPOPSNEXT_STORE_PASSWORD` / `APPOPSNEXT_KEY_PASSWORD`:

```shell
./gradlew :app:assembleRelease
```

Результат: `app/build/outputs/apk/release/app-release.apk`.
Для собственного распространения используйте свой keystore; установка обновлений поверх требует совпадения подписи. Шаги проверки и публикации для мейнтейнера описаны в [чек-листе релиза](RELEASE.md).

## Структура кода

Исходный код Android находится в `app/src/main/java/dev/izumi/appopsnext/`.

| Каталог | Назначение |
| --- | --- |
| `presentation/` | Экраны Compose, ViewModel и состояние интерфейса. |
| `appops/` | Команды, парсеры, обработка области действия, проверяемые транзакции записи и история изменений. |
| `privilege/`, `root/` | Режим работы, единая точка входа для привилегированных вызовов и root-службы libsu. |
| `nativebackend/`, `shizuku/` | Привилегированные подключения, нативные каналы и резервный UserService. |
| `apps/`, `settings/` | Поиск приложений, кэш метаданных и настройки пользователя. |
| `templates/`, `newapps/`, `batch/` | Хранение шаблонов, отслеживание установок и наблюдатель установок, возобновляемое применение правил и пакетные операции. |
| `guard/`, `backup/` | Экспериментальная «Защита настроек», создание резервных копий и восстановление конфигурации приложения. |
| `history/` | Разбор системной истории, планировщик обновлений, локальный кэш и архив отдельных записей. |
| `diagnostics/` | Отчёты о среде устройства и состоянии подключения. |
| `monitor/` | Экспериментальный «Мониторинг доступа»: регистрация слушателей через проброшенный binder, настройки точек, фильтрация событий, уведомления и журнал. |
| `update/` | Проверка релизов через GitHub API, сравнение версий, загрузка, проверка и установка APK обновления. |
| [`daemon/`](../daemon/) в корне репозитория | Демон на Go с белым списком разрешённых команд. |

Дополнительные материалы: [Архитектура](ARCHITECTURE.md) ·
[Привилегированные бэкенды](PRIVILEGED_BACKENDS.md) ·
[Наблюдения на устройствах](DEVICE_FINDINGS.md) ·
[Чек-лист релиза](RELEASE.md).
