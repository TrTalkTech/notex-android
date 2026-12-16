# NoteX

Заметки и задачи для Android. Текст хранится на устройстве. Синхронизация с S3 включается в настройках и начинает работать только после проверки подключения.

## Сборка

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

Нужен Android SDK. Путь к нему кладётся в `local.properties` (`sdk.dir`) — этот файл не коммитится.

Живые тесты MinIO пропускаются, пока не задан `NOTEX_MINIO_SECRET`.

Подписанный release: скопируйте `keystore.properties.example` в `keystore.properties` и укажите keystore. Пароли и файл ключа в git не входят.

```bash
./gradlew assembleRelease
```

Поддержка: support@laktapp.ru
