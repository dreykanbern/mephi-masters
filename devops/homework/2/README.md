# Домашнее задание 2 - Многоэтапная сборка Docker-образа и публикация в GHCR

Я упаковал в Docker [утилиту jar-check из первого задания](../1/).
Она проверяет, есть ли в JAR файл главного класса, указанного в манифесте.
При запуске без аргументов контейнер проверяет собственный `jar-check.jar`.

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
