# Security policy

## Scope

Smart Sunrise has no internet permission. It cannot send or receive anything over the network, and all its data,
alarms, settings and the log included, stays on the phone unless you export it yourself. That limits what a
vulnerability can do, but some still matter, for example:

- other apps abusing the alarm and timer requests the app answers, or its exported components
- data of the app becoming readable by other apps
- an alarm that can be silenced or stopped by another app or without the dismiss task that was set
- bundled data or sounds that are not what they claim to be

Missing or late alarms without such a cause are bugs: please use the [bug report](.github/ISSUE_TEMPLATE/bug_report.yml)
instead.

## Supported versions

Only the latest version gets fixes. The version history is in the [changelog](CHANGELOG.md).

## Reporting a vulnerability

Please do not open a public issue. Report it privately on GitHub instead: in the **Security** tab of this repository,
choose **Report a vulnerability**. Describe the problem, the steps to reproduce it, and the device, Android version and
app version you used.

You will get an answer as soon as possible. This is a project run in spare time, so a fix may take a while; you will
be told about the plan and credited in the changelog if you like.
