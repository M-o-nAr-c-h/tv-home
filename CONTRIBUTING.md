# Contributing

Thanks for helping. M-o-nAr-c-h is a small one-person project, so keep changes focused.

**The project is complete:** 1.0 is the final version, and this repository may never be updated again.
Issues and pull requests may stay unanswered, and new features won't be added. You're welcome to fork it under the MIT licence.

## Bugs

- **Bug:** open an issue with the *Bug report* form. Say which TV, which Android version and
  which look (theme) you were using. A fix is not promised.
- **Ideas:** new features won't be added here; fork the project to build your own.
- **Security problem:** don't open an issue; see [SECURITY.md](SECURITY.md).

## Changing the code

1. Fork the repo and make a branch.
2. Build with `powershell -ExecutionPolicy Bypass -File .\build.ps1`
   (see *Build from source* in the [README](README.md)).
3. Test on a real Android TV / Google TV if you can, using only the remote's keys
   (D-pad, OK, Back, Home). M-o-nAr-c-h must work without a mouse or touch screen.
4. Open a pull request and fill in the checklist (it may stay unanswered: the project is complete).

## Ground rules

- No ads, tracking, analytics or network calls beyond what a feature clearly needs.
- No personal data in commits: no `config.json`, backups, keystores, home addresses or IP
  addresses of your own devices. The `.gitignore` already blocks the common ones.
- Only add images you have the right to share, and credit them in `kit/wallpapers/CREDITS.txt`.
- Plain Java and Android APIs, no new libraries without asking first. The build uses no Gradle.

By contributing you agree that your work is released under the [MIT licence](LICENSE).
