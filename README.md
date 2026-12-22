# PocketPet + Jarvis v5
Orb skin (or pet skin). Tap = ask Jarvis, double-tap = action, hold = menu. Quick Settings tile "Jarvis".
Jarvis skills (offline): time/date, battery/storage/RAM/network/IP/device, timers, alarms, reminders (relative or "at 5 pm"),
notes, open any app, settings shortcuts, web/YouTube/maps search, flashlight, volume, media, home/back/recents/lock/screenshot
(accessibility), maths, unit conversion, jokes, dice/coin, daily briefing.

Voice input uses the Android keyboard. Enable Wispr Flow in Android's keyboard settings, select it as the active keyboard,
then dictate into Jarvis's text field using Flow's keyboard microphone. PocketPet does not record audio itself.

On Android 10 and later, choose **Set Jarvis as device assistant** in PocketPet settings and approve Android's system
prompt. Afterward, use the device's configured assistant gesture or button to open Jarvis. Android requires this
user-controlled opt-in; PocketPet cannot make itself the default assistant silently.

Optional Gemini API key: add a key from Google AI Studio in PocketPet settings for AI answers and natural-language actions.
The default model is `gemini-2.5-flash`; free-tier availability and quotas are set by Google and may change. Replies are
sent to Google when Gemini is used and spoken with Android text-to-speech when "Jarvis speaks replies" is enabled. The
key is stored in app-private storage and excluded from Android backup.
The assistant screen shows a conversation, quick prompts, and controls for selecting the Wispr Flow keyboard. Token use
is shown in Phone status.
