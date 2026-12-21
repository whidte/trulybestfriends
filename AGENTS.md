# Project Rules

- This project has two branches: `master` (Forge 1.20.1, working tree at `D:\trulybestfriends-master`) and `1.21.1` (NeoForge 1.21.1, working tree at `D:\trulybestfriends`).
- EVERY code change must be applied to BOTH branches and each branch must be compile-verified (`gradlew compileJava`).
- Before creating or modifying any file in this project, read `ARCHITECTURE.md` first to locate modules/classes and avoid unnecessary deep traversal.
- After creating or modifying any file in this project, update `ARCHITECTURE.md` (in both branches) to reflect the changes.
