# Contributing

Thanks for helping. This is an early version, so bug reports and feedback are as useful as code.

## Reporting a bug

Say what you did, what you expected and what happened, plus your Windows and JDK versions. For
autocomplete problems, attach `%USERPROFILE%\.rlpluginforge\jdtls.log`. Check logs and screenshots for
personal details, account names or access tokens before sharing them.

## Changing the code

1. Fork the repository and make a branch for your change.
2. Build and run the tests:

   ```powershell
   .\gradlew.bat build
   ```

3. Try your change in the running IDE:

   ```powershell
   .\gradlew.bat run
   ```

4. Open a pull request saying what changed and how you tested it.

Please keep to the style of the surrounding code (tabs, braces on their own lines), keep pull requests
to one subject, and discuss large changes or new dependencies in an issue first.

## Licensing of contributions

By submitting a contribution you agree that it is licensed under the same terms as the project
([GPL v3 or later](LICENSE), including the name condition in [NOTICE.md](NOTICE.md)), and that you have
the right to submit it. Don't paste in code you aren't allowed to license this way.
