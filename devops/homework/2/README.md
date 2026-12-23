# Домашнее задание 2 - Многоэтапная сборка Docker-образа и публикация в GHCR

Я упаковал в Docker [утилиту jar-check из первого задания](../1/).
Она проверяет, есть ли в JAR файл главного класса, указанного в манифесте.
При запуске без аргументов контейнер проверяет собственный `jar-check.jar`.

[Отчёт в PDF](docker.pdf)

## Запуск опубликованного образа

В [сборке № 7](https://github.com/dreykanbern/mephi-masters/actions/runs/51279074430/job/158402175192)
я опубликовал [образ с тегом build-7 в GHCR](https://github.com/users/dreykanbern/packages/container/mephi-jar-check/1827641891?tag=build-7).
Для запуска нужен Docker с поддержкой `linux/amd64`. Вход в GHCR не требуется.

```bash
docker pull ghcr.io/dreykanbern/mephi-jar-check:build-7
docker run --rm ghcr.io/dreykanbern/mephi-jar-check:build-7
```

При успешной проверке программа выводит `Main-Class: ru.mephi.jarcheck.Main`,
поздравление и ёлочку. Контейнер завершает работу с кодом `0`.
Для цветного вывода в терминале добавьте `-t` после `docker run`.

Чтобы проверить другой JAR, положите его в текущую папку под именем
`example.jar`. Подключите файл только для чтения и передайте путь внутри
контейнера последним аргументом.

```bash
docker run --rm -v "$PWD/example.jar:/input/example.jar:ro" \
  ghcr.io/dreykanbern/mephi-jar-check:build-7 /input/example.jar
```

## Сборка образа

Команды выполняются из корня репозитория. Контекст сборки содержит
исходники первого задания и его `pom.xml`.

```bash
docker build -f devops/homework/2/Dockerfile -t jar-check:dev devops/homework/1
docker run --rm jar-check:dev
```

В [Dockerfile](Dockerfile) два этапа.

1. В `build` Maven с JDK 17 выполняет `mvn -B -ntp verify`. Команда компилирует
   проект, запускает тесты JUnit и собирает исполняемый JAR.
2. В `runtime` из первого этапа копируется только `jar-check.jar`. Программа
   работает на JRE 17 от пользователя с UID 10001. В `ENTRYPOINT` задан запуск
   Java, а `CMD` передаёт путь к проверяемому файлу.

## Публикация в GitHub Container Registry

Я добавил задание `docker` в [ci-cd.yml](../../../.github/workflows/ci-cd.yml).
Оно запускается после успешного `build` при `push` в `main` или
`devops/homework/docker`.

`docker build -t` сразу присваивает образу тег `build-N`, где `N` — номер
запуска GitHub Actions. Метка `org.opencontainers.image.revision` хранит
полный хеш коммита. После пробного запуска контейнера `docker/login-action`
входит в GHCR с помощью встроенного `GITHUB_TOKEN`. Право `packages: write`
получает только задание `docker`.

Команда `docker push` публикует образ. Затем на раннере удаляется тег,
образ скачивается из GHCR командой `docker pull` и запускается ещё раз.
