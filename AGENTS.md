# Agent instructions

Read [docs/plan.md](docs/plan.md) and [docs/architecture.md](docs/architecture.md)
before you write code. If a document is wrong, change it in the same pull request
and say why.

## Work

- `main` changes only through pull requests. Work in your own worktree and branch.
- Every pull request closes an issue. If there is none, create it first.
- Titles use Conventional Commits, for example `feat(reader): add text size control`.
- No co-author or bot trailers.
- Open the pull request as soon as your branch is verified and pushed. Once all required checks are green and review feedback is resolved, squash-merge it yourself (`gh pr merge --squash --delete-branch --admin` when branch protection requires a review) without asking. Releases and deploys still need owner approval.
- Server changes go to `Christian-Gennari/Nostos` and follow its `AGENTS.md`.
- Do not start work from a later milestone while the current gate is open.

## Code

- `shared/` contains no Android or UI code.
- Screens read from the local database, never directly from the network.
- Do not add Google Play Services, analytics or any proprietary library.
- No hard-coded text, colours or sizes. Use resources and theme tokens.
- Never log tokens, book text or notes.
- **Intent first, method second.** When one user intent has multiple ways to accomplish it (for example, adding a book to To read manually or from the library, or listening to an ebook via read-along, the full audiobook player, or read-aloud), show **one** control for the intent — never two or more competing buttons on the same screen. Tapping that control reveals the methods in a polished `NostosSheet` with `NostosChoiceRow` items (icon tile, clear title, short description, chevron), not a bare floating dropdown. Never duplicate the same action across the top bar, bottom bar, overflow menu, and floating bars at once.

## Verify

- Use the emulator through the T3 Code device tools when they are available.
- A UI change needs before and after screenshots in light and dark.
- On `omenhub`, run builds and tests through `lg run -- <command>`.
- Report the checks you ran and their real results.
