# Домашнее задание 3 - CI/CD для JAR Check API

Я добавил к [утилите из первого задания](../1/) HTTP API. Сервис принимает
JAR, читает `Main-Class` и проверяет наличие соответствующего файла `.class`.
Он не извлекает файлы из архива на диск и не запускает загруженный код.

[Отчёт в PDF](ansible.pdf)

## Запуск

[Образ из GHCR](https://github.com/users/dreykanbern/packages/container/mephi-jar-check/1843981133?tag=api-5760eb3b55b7)
доступен без авторизации. Понадобится Docker с поддержкой `linux/amd64`.
Из корня репозитория скачайте образ и запустите контейнер в первом терминале.

```bash
image=ghcr.io/dreykanbern/mephi-jar-check:api-5760eb3b55b7
docker pull "$image"
docker run --rm --read-only --tmpfs /tmp:rw,noexec,nosuid,size=16m \
  --cap-drop ALL -p 127.0.0.1:8080:8080 "$image"
```

Во втором терминале проверьте готовность сервиса. Затем соберите тестовый
JAR командой Maven и отправьте его на проверку.

```bash
curl -fsS http://127.0.0.1:8080/health
mvn -B -ntp -f devops/homework/1/pom.xml verify
curl -fsS -H 'Content-Type: application/java-archive' \
  --data-binary @devops/homework/1/target/jar-check.jar \
  http://127.0.0.1:8080/check
```

Первый запрос возвращает `OK`. Второй возвращает `Main-Class: ru.mephi.jarcheck.Main`.
Для проверки своего архива замените путь после `@`. Временный файл удаляется
после обработки. Предельный размер запроса составляет 1 МиБ. Размер манифеста
после декомпрессии ограничен 64 КиБ.

## Сборка и E2E

[Dockerfile](Dockerfile) использует Maven с JDK 17 для сборки. На финальном
этапе я обновляю пакеты Alpine в образе с JRE 17 и копирую из первого
этапа только JAR. Процесс запускается от непривилегированного пользователя
и слушает порт 8080.

```bash
docker build -t jar-check-api:dev -f devops/homework/3/Dockerfile devops/homework/1
devops/homework/3/tests/run.sh jar-check-api:dev
```

[Сквозные тесты](tests/e2e.py) отправляют запросы к контейнеру на свободном
порту. Для проверки я беру исполняемый JAR из образа и ожидаю ответ `200`
с именем класса. Если удалить класс из копии архива, сохранив манифест,
API должен вернуть `422`. Для слишком большого файла ожидается код `413`.
Сервис работает без БД, очередей и сторонних API.

## GitHub Actions

[Workflow JAR Check API](../../../.github/workflows/jar-check-api.yml) запускается
при `push` с изменениями исходников, тестов, зависимостей, Dockerfile,
сценариев CI, Ansible или самого workflow. Предусмотрен и ручной запуск.

| Задание | Что делает |
| --- | --- |
| `security` | Gitleaks проверяет историю Git, Semgrep анализирует Java-код, Trivy проверяет прямые и транзитивные зависимости из списка CycloneDX. Отдельный шаг проверяет Dockerfile, Ansible и Compose. |
| `unit` | Параллельно с проверками безопасности Maven запускает тесты JUnit 5 и собирает JAR для контрольного HTTP-запроса. |
| `image` | Собирает образ после успешных проверок, сканирует пакеты ОС и JAR с помощью Trivy, запускает E2E и публикует проверенный образ в GHCR. |
| `deploy` | Получает digest из `image`, дважды запускает Ansible по SSH и проверяет ответы API на сервере. |

[Проверка IaC](ci/iac.sh) запускает Hadolint для Dockerfile и `ansible-lint`
для playbook и inventory. Затем она проверяет конфигурацию Docker Compose.
Порт должен быть привязан только к `127.0.0.1`, файловая система доступна
только для чтения, а привилегированный режим и повышение прав запрещены.
Для контейнера также проверяется сброс всех дополнительных прав Linux
через `cap_drop: ALL`.

[Trivy](ci/security.sh) сканирует образ из Docker на раннере до входа в GHCR.
Находки Semgrep и Gitleaks, нарушения правил IaC, уязвимости HIGH или CRITICAL
в зависимостях или образе, сбой сканера или теста блокируют публикацию.
В разделе **Artifacts** хранятся `security-reports`, `unit-reports`,
`image-scan` и `e2e-reports` в течение 14 дней.

Публикация и деплой разрешены только для `main` и `devops/homework/ansible`.
Остальные ветки проходят проверки вплоть до E2E. Тег состоит из `api-`
и первых 12 символов хеша коммита. Для публикации используется встроенный
`GITHUB_TOKEN`, для скачивания публичного образа на сервере вход не нужен.

## Развёртывание

На отдельном сервере нужны Linux, Python 3, SSH, sudo, Docker Engine и Docker Compose.
[Playbook](ansible/deploy.yml) обращается к серверу по псевдониму `api`
из [inventory](ansible/inventory.yml). В настройках GitHub я создал окружение
`jar-check-api` и ограничил его двумя ветками публикации.

Для повторения на другом сервере администратор один раз устанавливает
[сценарий управления](ansible/jar-check-control) в
`/usr/local/sbin/jar-check-control` и [файл Compose](ansible/compose.yml)
в `/opt/mephi-jar-check/compose.yml`. Оба файла и каталог принадлежат
администратору. Пользователю деплоя достаточно SSH-доступа по отдельному
ключу и права запускать только этот сценарий через `sudo -n`. Сценарий
принимает только идентификатор образа учебного пакета.

В GitHub Environment Secrets задаются `DEPLOY_HOST`, `DEPLOY_PORT`,
`DEPLOY_USER`, `DEPLOY_SSH_KEY` и `DEPLOY_KNOWN_HOSTS`. Последний содержит
проверенный ключ хоста Ed25519 для псевдонима `jar-check-api`.
Проверка ключа хоста обязательна.

Порт `18083` доступен только на самом сервере через `127.0.0.1`.
Ansible сравнивает digest работающего контейнера с опубликованным.
Если они совпадают, скачивание и обновление пропускаются. Оба прогона
проверяют `GET /health` и отправляют JAR на `POST /check`. Второй прогон
должен завершиться с `changed=0`, иначе задание завершается с ошибкой.

В [запуске № 3](https://github.com/dreykanbern/mephi-masters/actions/runs/51808861585)
прошли 11 тестов JUnit и 3 сценария E2E. Trivy проверил 73 пакета Alpine
и JAR без обнаруженных уязвимостей. Проверки Dockerfile, Ansible и Compose
не выявили нарушений. В [журнале деплоя](https://github.com/dreykanbern/mephi-masters/actions/runs/51808861585/job/160169674506)
первый запуск Ansible показал `changed=2`, а повторный показал `changed=0`.
В обоих случаях сервер вернул HTTP 200 на оба запроса.
