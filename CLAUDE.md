# Maru: development instructions

This file takes precedence over `GEMINI.md`, which has the Gradle commands and additional rules on `.aistudio/` renders, the web
preview, and never changing the Companion application ID or signing. Follow those too.

## Development workflow
- Keep changes focused and avoid unrelated refactoring.
- Respect concurrent work by other agents.
- Never commit, push or merge unless explicitly requested.
- Always provide a suggested conventional commit message.
- Keep final reports concise.

## Verification and efficiency
- Use proportionate verification.
- Run only directly relevant targeted tests.
- Static review is sufficient for trivial text changes.
- Never run the full test suite or assemble APKs unless explicitly requested.
- Leave full regression testing to GitHub Actions.
- Avoid verbose logs and redundant Gradle executions.
- Do not investigate unrelated failures unless requested.
- Clearly report unverified changes.

## Android product flavors
- Companion is the default development edition.
- Use flavored Gradle tasks.
- Never build both editions simultaneously.
- Preserve compatibility with both editions.

## Product philosophy
- Maru is a real male dog with an independent, affectionate, stubborn and subtly snarky personality.
- Living Companion features must work entirely offline.
- AI is optional enrichment only.
- Preserve existing artwork and visual identity.
- Never fabricate game data or character history.
