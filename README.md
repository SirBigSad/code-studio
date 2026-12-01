# Code Studio

A code editor for your phone that works on a GitHub repo and builds Android apps in the cloud.

- **Files**: browse the repo, create, rename and delete files.
- **Editor**: syntax colours (Kotlin, XML, YAML, TOML, Markdown, SQL, JSON), line numbers,
  auto-indent, a symbol bar above the keyboard, find and replace, undo/redo, go to line.
  Edits are saved on the phone as drafts until you commit.
- **Changes**: see exactly what you changed, then commit everything to GitHub in one go.
- **Builds**: watch the GitHub Actions build live. If it fails, tap an error to jump to the
  exact line. If it passes, tap **Install on this phone**.
- **New project**: puts a minimal Kotlin + Compose app and a cloud build into an empty repo.

## Install

Open the latest **Release** of this repo on your phone and tap the `.apk`.

## Set up

In the app's Settings, enter `owner/repo`, the branch, and a fine-grained GitHub token limited
to that repo with **Contents**, **Actions** and **Workflows** set to *Read and write*.
The token is stored only on the phone, encrypted with the Android Keystore.

Code Studio builds itself with the workflow in `.github/workflows/build.yml`.
