# RingReminder — Privacy Policy

_Last updated: 2026-12-03_

RingReminder is an offline application for the POCO F9 Ultra rear LED ring. This policy
explains, plainly, what the app does and does not do with your information.

## Short version

RingReminder collects nothing, sends nothing, and has no servers. It has **no internet
permission at all**, so it is technically unable to transmit any data off your device.

## Data the app does not collect

The app does **not** collect, store off-device, sell, or share any personal data, including:

- the content of your notifications,
- your contacts, call log, or phone number,
- analytics, crash reports, advertising identifiers, or usage statistics,
- your location.

## What the app reads on the device, and why

To do its job, the app reads some information **locally on your phone only**. None of it
leaves the device.

- **Notifications (Notification Access).** The app sees active notifications to know which
  app a notification came from, its category (message, call, missed call) and its channel,
  so it can light the ring for the apps and types you chose. It reads notification title/text
  only to recognise a "missed call" wording, and then discards it. Notification content is
  never stored or transmitted.
- **Phone state (READ_PHONE_STATE).** Used only to detect that a call is **ringing for you**,
  so the ring can strobe for the whole incoming call. It is not used for outgoing calls and
  the phone number is not read.
- **Installed apps (QUERY_ALL_PACKAGES).** Used only to show you a list of apps to choose
  from, and to display each monitored app's name and icon. The list stays on the device.
- **Your settings.** Your chosen apps, patterns and preferences are saved locally with
  Android's DataStore (Preferences), in the app's private storage. Backup is disabled, so
  they are not copied into any cloud backup.

## Permissions summary

| Permission | Purpose | Leaves device? |
|---|---|---|
| Notification Access | Know which app/type a notification is, to light the ring | No |
| READ_PHONE_STATE | Detect an incoming call ringing for you | No |
| QUERY_ALL_PACKAGES | Show the app picker and app names/icons | No |
| POST_NOTIFICATIONS | Show the "ring active" status with a Turn-off button | No |
| FOREGROUND_SERVICE (special use) | Keep the reminder running reliably | No |
| WAKE_LOCK | Keep timing exact while the ring is active | No |
| RECEIVE_BOOT_COMPLETED | Resume reminders after a restart | No |
| REQUEST_IGNORE_BATTERY_OPTIMIZATIONS | Optional: keep timing exact with the screen off | No |
| (no INTERNET permission) | The app cannot access the network | — |

## Children

The app is a utility and is not directed at children. It collects no data from anyone.

## Changes

If this policy changes, the updated version will be published at the same location with a new
"Last updated" date.

## Contact

Questions about this policy: open an issue at https://github.com/gkwiatkowski817/RingReminder/issues
