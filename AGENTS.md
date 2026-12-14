# Agent Instructions — Etched

Read these before making changes:
- **Repo rules:** [.agent/rules/repo-rules.md](.agent/rules/repo-rules.md)
- **Feature audit:** [docs/FEATURES.md](docs/FEATURES.md)
- **Roadmap:** [docs/ROADMAP.md](docs/ROADMAP.md)
- **GeckoView API notes:** [docs/api-notes.md](docs/api-notes.md)

Build & test command (throttled for 4-core / 8 GB hosts — always test `:app`, never build or use `:harness`):
```bash
nice -n 15 ionice -c 3 ./gradlew :engine-api:test :browser:testDebugUnitTest :core-ui:testDebugUnitTest :app:assembleRelease --max-workers=2 --no-daemon -Dorg.gradle.jvmargs="-Xmx2g"
```
