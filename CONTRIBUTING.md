# Contributing

English | [日本語](CONTRIBUTING.ja.md)

## Issues are welcome

- Bug reports
- Feature requests
- Reports of breakage caused by changes on the Soracom side

When reporting a bug, include the device, the Android version, the app (Diptera
or Diptera Core) and its version, and what you did and what happened. **Do not
paste the private key of a virtual SIM, or values such as the SIM ID.** Anyone
can read issues.

## Code pull requests are not accepted for now

This repository is Diptera Core. Diptera, on Google Play, is Diptera Core plus
paid features, and its source is not public.

Code contributed from outside can only be used under the GPL, so it cannot go
into Diptera. To keep the two editions from drifting apart, the author writes
all the code for now.

Proposed fixes in an issue are welcome. The author will use them as a reference
and rewrite them.

This policy will be revisited if many people want to contribute code. In that
case, contributors would be asked to sign a contributor license agreement (CLA)
so the code can also be used in Diptera.

## Wording in comments and docs

Comments, test names and log messages in the code are written in English. Docs
are written in English and Japanese. Use standard software development terms,
not coined metaphors.

Identifiers (classes, functions, variables, string resource names, ids) use
standard English that names the role. When the name on screen changes, rename
the ids, classes, files and string resources to match.

## Where decisions live

Decisions that branch the app's behavior are written once, in `engine.decision`,
as pure functions of facts. `engine.state.AppState` combines the facts and is
the only place that publishes the results, read-only. Screens and the engine
read results from `AppState`; packages that own facts never read it. The Store
edition follows the same rule with `store.model`, `store.decision` and
`StoreEdition`. `ArchitectureTest` (Konsist) fails the build when a change breaks
these rules.

## The user guide

`docs/guide/` is the user guide, for people using the app rather than building it.
Each page is `<page>.md` in English and `<page>.ja.md` in Japanese; change both
together. Describe what is on screen, using the labels from the string resources,
and update the guide in the same change as the screen.

Write "the app", not the app's name, so that apps built on Diptera Core can publish
the guide as their own. Where such an app differs, the page has a slot:

```markdown
<!-- slot: vsim-storage -->
What Diptera Core does.
<!-- /slot: vsim-storage -->
```

An app that publishes the guide replaces the text between the two comments, fills
an empty slot, or removes the text, such as notes meant only for developers, with
an empty replacement. GitHub does not render the comments, so the page reads as
Diptera Core's guide. Keep each slot a whole paragraph or section, and keep the
page correct without it. Images go in `docs/guide/images/`; an app replaces one by
providing a file with the same name. A whole page can be replaced the same way.

To show a control's icon, put `<!-- icon: name -->` next to the words that name it,
where `name` is the drawable `ui/src/main/res/drawable/ic_<name>.xml` the screen uses:
`the gear <!-- icon: settings --> at the top right`. GitHub hides the comment, so
the sentence must name the control without it; an app that publishes the guide
can show the icon there.
