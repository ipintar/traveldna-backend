# TravelDNA Backend — Agent Instructions

## Context and scope

TravelDNA is a mobile app for smart travel planning. The goal is a quality, free Android and iOS MVP with minimal infrastructure costs and straightforward maintenance. The sole developer primarily works in Java; Codex assists with development. Web support comes later.

This repository owns the Java REST API, persistence, Flyway migrations, and backend tests. The companion mobile app delivers Android first and retains iOS support. Do not introduce CI/CD until requested.

Complete only the requested task. Do not expand scope, start the next feature, or add documents, libraries, modules, or infrastructure without a concrete need.

## Agreed stack

- Mobile: Kotlin Multiplatform, Compose Multiplatform, shared Android/iOS UI, Material 3, Gradle Kotlin DSL, Wrapper, and Version Catalog. Introduce Coroutines/StateFlow, Ktor Client, and kotlinx.serialization as features require them.
- Backend: Java 25 LTS, preferably Eclipse Temurin; stable compatible Spring Boot 4, Web MVC, Data JPA/Hibernate, PostgreSQL, Flyway, Maven Wrapper, REST, JUnit, Testcontainers, and Docker. Security and validation are introduced when required by concrete features. See README for the verified versions and local run instructions.
- Future integrations: MapLibre Compose, Geoapify, Supabase Auth, and GitHub Actions. Do not introduce them ahead of actual needs.
- This is the standalone backend repository. The companion Kotlin app lives in traveldna-mobile. Use JDK 25 for Maven and keep the working directory at this repository root so .env is loaded. Preserve the existing traveldna Docker Compose project name and database volume. Never overwrite .env or remove database volumes during routine setup. Coordinate API contract changes with the mobile client; do not modify that repository unless requested.

## Architecture and code

Apply KISS, YAGNI, and DRY where useful. Organize backend code by layer: controller, service, repository, entity, and model (API requests and responses). Add other packages only when they have a concrete responsibility; do not create empty packages. Separate responsibilities without unnecessary abstractions. The future backend will be a modular monolith.

Do not introduce microservices, Kubernetes, event sourcing, CQRS, complex DDD, unnecessary Clean Architecture layers, premature optimization, generic base classes, or a DI framework without a real need. Avoid unrelated refactoring. Explain proposed changes to the agreed architecture or stack and obtain approval.

Use English for class, method, variable, and package names, UI text, code comments, documentation, agent instructions, and other repository prose. Prefer self-explanatory code; comments should explain only non-obvious decisions. Do not duplicate business logic. Centralize configuration and versions; do not embed local paths or environment-specific values in source code.

Use imports and short class names in Java code and tests. Do not write fully qualified type names inline unless a conflicting simple name or framework requirement makes it necessary. Keep runtime SQL/JPQL and direct JDBC/EntityManager access in the repository layer; controllers, services and WebSocket handlers should call repository methods. Flyway SQL migrations and database setup/assertions in integration tests remain in their appropriate files. Check these boundaries before finishing a change.

Use Lombok for repetitive backend code: prefer `@Getter` and a protected `@NoArgsConstructor` for JPA entities, and `@RequiredArgsConstructor` with final fields for constructor injection. Keep DTOs as Java records and business/update methods explicit. Do not apply `@Data`, blanket setters, or generated entity equality/string output without a concrete need. Keep Lombok compile-time only, with its version managed by Spring Boot and no runtime dependency. Prefer modern, readable Java that preserves runtime efficiency; annotations are not a substitute for sound database access and transaction design.

For JPQL DTO projections, prefer selecting the required fields explicitly and returning the DTO record from the repository method, letting Spring Data JPA generate the constructor expression. Avoid fully qualified DTO constructor names in query strings when automatic rewriting supports the query. Keep selected fields in constructor order and verify the projection with a relevant integration test. Retain entity queries where managed entities or locking are required; do not convert native SQL queries merely for stylistic consistency.

## Scalability and resource efficiency

Write code that can support a growing number of users while keeping infrastructure costs and maintenance low. For each feature, consider its impact on database access, API response sizes, network traffic, memory use, and concurrent requests. Use pagination for potentially large collections, avoid N+1 queries and unnecessary repeated requests, and add database indexes when justified by actual access patterns. Keep backend services stateless where practical and enforce data integrity under concurrent operations. In the mobile app, keep expensive work off the UI thread and avoid loading or retaining unbounded data. Apply these principles where relevant to the requested feature; do not introduce speculative infrastructure, caching, or architectural complexity without a concrete need.

## Versions

Check current official sources before selecting or changing versions. Choose the latest stable, mutually compatible Kotlin and Compose versions, and check the Gradle/AGP/JDK/Xcode compatibility matrix. The mobile Gradle JDK may differ from the backend JDK. Compatibility and stability take priority over using the absolute latest version of every component.

Do not use dynamic versions or alpha, beta, RC, EAP, milestone, or snapshot releases without prior approval. If a library is available only in beta, explain the risks and propose a stable alternative. Avoid deprecated APIs when stable replacements exist. Keep mobile versions in the Version Catalog, except for the Wrapper configuration itself. Use Spring Boot dependency management in the future backend. Document selected versions and their rationale in the README.

## Testing

Run relevant available builds and tests. Verify the Android debug build; verify iOS on macOS with Xcode. Add meaningful behavior tests for new business logic. Do not add tests that merely mirror the static screen implementation. Keep fixes minimal and justified. Never claim a build or test passes without actually running it. Report exact commands, results, and unverified areas.

## Git and security

Inspect repository status before making changes and preserve existing user changes. Do not commit or push without explicit approval. Do not run destructive Git or filesystem commands without approval. Do not install system tools, change global settings, or delete existing files without approval.

Never put passwords, API keys, certificates, signing files, or other secrets in Git or logs. Ignore local configuration and generated files. Check whether each new dependency is necessary. Use official sources and the Wrapper; do not add untrusted repositories.

## Communication

Communicate with the user in Croatian. Write all project documentation, agent instructions, comments, and other repository prose in English. Before implementation, inspect the environment and repository, then present a short plan, selected versions, and blockers. If prerequisites are missing, continue with feasible work and clearly describe required manual steps. In the final response, summarize the implementation, structure, versions, checks actually performed, run instructions, limitations, and a suggested next task. Stop after completing the requested task.
