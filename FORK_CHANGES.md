# Changes to Mojo's files

Everything Stars-specific lives in new files (`app_mojo/stars.gradle`, `app_mojo/src/stars/`).
These are the only edits to files that come from MojoLauncher. Check them when a Mojo update pull request has conflicts.

| File | Change | Why |
|---|---|---|
| `app_mojo/build.gradle` | Last line: `apply from: 'stars.gradle'` | Adds the Stars flavor without touching Mojo's build setup |
| `README.md` | Rewritten for Stars Pixelmon (Mojo credited and linked, third party list kept) | The repo's front page is about Stars. On a conflict, keep the Stars version and copy any new third party entries from Mojo's |

Mojo's **Android CI** workflow (`.github/workflows/android.yml`) is turned off in the repo's Actions settings, not edited: its task names don't exist with the Stars flavor. Stars releases use `stars-release.yml`.

## After merging a Mojo update

```bash
./gradlew :app_mojo:updateStarsStrings
```

If Mojo added or changed a string that contains its name, the build fails with "Stars name overrides are out of date" until this is run.
