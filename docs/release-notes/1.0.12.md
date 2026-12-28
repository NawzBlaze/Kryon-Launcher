# Kryon Launcher v1.0.12 — Play is never blocked by a guess

## "Cannot start: fabric-api, mixinextras"

That message was mine, and it was wrong. v1.0.10 added an automatic
missing-dependency repair after a real crash (MoreCulling needed cloth-config
and nothing installed it). v1.0.11 then made that repair a **gate**: if the
install could not be completed, the launcher refused to start the profile.

Two mistakes compounded it:

- **`mixinextras` is not a mod you can install.** MixinExtras ships *inside*
  Fabric Loader 0.15+. No jar provides it, Modrinth has no project for it, so
  that install could never succeed — and because the repair installed all
  dependencies in one batch, that single impossible id also made `fabric-api`
  look uninstallable.
- **A heuristic outranked the loader.** Fabric Loader is the authority on
  whether a dependency is missing; the launcher was not.

## What happens now

- MixinExtras and the loader's other internal ids are recognised as built in.
- Each dependency installs on its own, so one unobtainable id cannot fail the
  rest.
- If something is still missing you get a **Heads-up** banner and a warning
  card naming the Discover fix — and **Play still works**. If the dependency
  really is missing for your version, Fabric stops the launch and Kryon's crash
  report says so in plain language.

Fixes from 1.0.10–1.0.11 stay: real dependencies are still installed
automatically, using the jar's own `fabric.mod.json`.

## Also in this release

Nothing else changed. The interface plan from 1.0.11 (one render scale and one
GUI scale per session) and the new loading screen are unchanged.
