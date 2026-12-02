# CLAUDE.md

Entry point for AI assistants working on this repo. Before doing anything, read:

1. `doc/ai/claude.md` — project context, decisions, external API status, current state, session log
2. `doc/ai/rules.md` — coding conventions, workflow, documentation duties

Human-facing docs: `README.md` (setup/overview), `doc/user/YYMMDD.md` (daily work logs, Korean).

Quick facts: Spring Boot 3.3.5 / Java 21 / Thymeleaf / MySQL / Kakao Map / KMA API Hub. Port 8888. Windows + PowerShell, use `.\gradlew.bat`. Owner speaks Korean.

## Running tests on MySQL

Left from the 2026-11-30 check (low priority, see `doc/ai/claude.md` 2026-12-02): notification WS alert reload per message, `UnreadService.dmRooms` N+1, cleanup of blocked users' old alerts and withdrawn users' mentions. Next migration = V23.

How to run tests on MySQL without touching the owner's `nadeuri` DB: create a temporary DB, set env `SPRING_DATASOURCE_URL/USERNAME/PASSWORD/DRIVER_CLASS_NAME`, `SPRING_FLYWAY_ENABLED=true`, `SPRING_JPA_HIBERNATE_DDL_AUTO=validate`, run `test` with a separate build directory (`-I` init script moving `layout.buildDirectory`) and `--project-cache-dir`, then drop the DB. Never print the password.
