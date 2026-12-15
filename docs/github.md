# Загрузка на GitHub

Целевой репозиторий: https://github.com/crsed21/Minecraft-Worldbuilding-Tool

## Первая отправка

Выполняйте команды из корня проекта. Основная ветка — `main`, удалённый репозиторий — `origin`. Инструкция ниже подходит для первой публикации нового клона без истории; если коммиты уже есть, используйте обычные `git add`, `git commit` и `git push` для своих изменений.

Проверьте настройки автора:

```sh
git config user.name
git config user.email
```

Если они пустые, задайте свои имя и email для коммитов (можно использовать свой GitHub noreply email):

```sh
git config user.name "YOUR NAME"
git config user.email "YOUR EMAIL"
```

Проверьте состав первого коммита и отправьте его:

```sh
git add .
git diff --cached --stat
git commit -m "Initial import of Minecraft Worldbuilding Tool"
git push -u origin main
```

При запросе авторизации войдите в GitHub через Git Credential Manager. Если удалённый репозиторий уже содержит коммиты, сначала выполните `git fetch origin` и сравните историю; не используйте принудительную отправку для перезаписи удалённых изменений.

## Что включено

Исходники редактора, актуального мода и старого прототипа, тесты, документация, схема проекта, демонстрационные пакеты, графика, lock-файл npm и Gradle Wrapper мода.

## Что остаётся локально

`.tools/`, `.gradle/`, `build/`, `run/`, `install/`, `node_modules/`, `editor/dist/`, `editor/release/`, `previous-versions/`, `npc-projects/`, логи, настройки IDE и извлечённые сторонние исследовательские данные. Исходные спрайты включены, дублирующий `Journal_Book_Sprites.zip` исключён.

Эти файлы не удаляются. Для сборки старого прототипа отдельно нужен исходный CustomNPCs JAR в `libs/`; инструкция сохранена в [legacy-prototype.md](legacy-prototype.md).
