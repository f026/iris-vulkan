# Iris Vulkan · состояние на 13 декабря 2026

База `f026/iris-vulkan`, ветка `vulkan-port`, commit `ffdb78a1be2fe73b150705fb598b82fbef3f7a61`, tree `564728e5b593dae7a0b41ff2219344cb3a9532a1`. Цель — Minecraft 26.3, Java 25.

## Milestone 1 · локальный прототип, ожидает интеграционной проверки

Внесены изменения в RenderTarget, RenderTargets, GpuFramebuffer, IrisMixinPlugin и mixins.iris.json. Добавлены RenderTargetTestRenderer, три диагностических Mixin в VKOnly_RenderTargetTest.java и проверка маршрутизации в common. Обычный shader pipeline на Vulkan остаётся выключенным. VulkanMod не используется.

- GPU-путь создаёт пару RGBA8 для тестового colortex0 и использует отдельную D32_FLOAT. Снимки глубины, mipmaps, тени и загрузка shader packs в тест не входят.
- Прототип проверяет последовательность записи и чтения в пределах кадра, а также смену сторон между кадрами. Сохранение содержимого предыдущего кадра не проверяется.
- До и после правок запуск wrapper остановился на скачивании Gradle 9.7.1 с services.gradle.org (Network is unreachable). Компиляция с Minecraft, Fabric, NeoForge и выполнение Gradle test не подтверждены.
- В отдельной среде Java 21 с временными тестовыми заменами зависимостей проверены реальные исходники основных классов targets и RenderTargetRoutingTest. Пройдены 1000 переключений, 5 отказов выделения, замена глубины, инвалидация, повторный destroy, resize и reload. За 1003 модельных кадра записано 3009 вызовов draw. Это проверка логики. Заменители не проверяют бинарный API, Mixin, GLSL, Vulkan или драйвер. В патч входит тест маршрутизации, временный стенд в проект не включён.
- Следующий шаг — собрать с реальными зависимостями и выполнить [проверки](PERFORMANCE.md). Особое внимание требуют выбор backend по options.txt, сигнатуры Mixin, компиляция fullscreen triangle, соответствие форматов и вывод после GameRenderer.render. Проверить обе платформы загрузки и отсутствие регрессий GL.

[Устройство прототипа](ARCHITECTURE.md)
