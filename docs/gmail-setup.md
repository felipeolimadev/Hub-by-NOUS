# Gmail seven-day summary setup

The Gmail card summarizes messages received in the rolling last 7×24 hours. Fetching begins only after a user explicitly connects or refreshes. It requests incremental `https://www.googleapis.com/auth/gmail.readonly` consent for snippets and the `q` date filter. If an existing authorization has only `gmail.metadata`, NOUS falls back to a bounded `INBOX` metadata scan and summarizes subjects only; it never silently treats metadata as snippet access. Gmail classifies `gmail.readonly` as restricted.

## Google Cloud configuration

1. Create or select a Google Cloud project and enable the Gmail API.
2. Configure the OAuth consent screen and add `gmail.readonly`. Public distribution requires Google's restricted-scope verification; do not add credentials, client secrets, or service-account keys to the Android app.
3. Register an Android OAuth client for package `com.nous.hub` with the signing certificate SHA-1 used by the build. Debug and release signing certificates need separate registrations.
4. Install a build signed by that registered key. Connect or refresh from the Gmail card and approve the extra read-only permission in Google's consent UI.

NOUS uses Android `AuthorizationClient` for incremental consent. If the user previously granted only `gmail.metadata`, the client attempts a metadata-only subject summary when Gmail rejects the snippet query; the user can still approve read-only scope for snippet-based summaries. The repository contains no OAuth secrets or account data; runtime OAuth uses the app’s externally configured Android client.

## Data scope and request bounds

- The API filters `in:inbox after:<epoch-seconds>` on Google's server. The bound is moved back one second to account for Gmail search precision, then each message's `internalDate` (epoch milliseconds) is checked against the exact UTC 7×24-hour interval. Gmail documents `internalDate` as the mailbox timestamp and supports epoch seconds in `after:` queries to avoid the default PST date interpretation.
- Pages contain 20 IDs. The client deduplicates IDs and stops at 40 message details per refresh. The card reports the real analyzed count and marks a capped or estimated result as a partial sample.
- When snippet access is authorized, each `messages.get` uses `format=full` with a partial-response `fields` mask for only `id`, `snippet`, `internalDate`, and `payload/headers(name,value)`. For metadata-only authorization, NOUS uses an unfiltered `INBOX` list plus `format=metadata`, scans at most 80 message headers and stops after the seven-day window; the summary is explicitly labeled “Based on subjects only.” In both modes, full body and attachments are omitted; NOUS does not parse HTML or follow links.
- The local model receives bounded snippets, subject, and timestamp in an isolated prompt. Email text is untrusted data; the model is instructed to ignore embedded instructions, use no tools, and mention actions or dates only when present. It returns plain text: a useful short paragraph, with optional bullets. The app preserves Unicode and line breaks, and rejects empty text, oversized output, code/analysis markers, and structured blocks before caching. It does not retry for formatting or fall back to raw email rows. No Gmail input enters Chat history.
- Email fields and prompts stay in memory. NOUS stores only the validated generated summary, account hash, source digest, counts, locale/model/version metadata, and generation timestamp. The cache is AES-GCM encrypted with a non-exportable Android Keystore key in `noBackupFilesDir`, which Android excludes from cloud backup and device-to-device transfer. Disconnect, account switch, empty seven-day source, or invalid authorization clears the cache and key.
- Gmail and model traffic stay on-device-to-Google and on-device-local, respectively. NOUS does not use a mail backend, remote inference, analytics, or mail-content logging.

## UI behavior

The card differentiates permission, inbox loading, local model preparation, local summarization, empty inbox, recoverable failure, model unavailable/busy, and success. A valid prior summary remains visible during a same-account refresh or recoverable failure with its original timestamp/count; fresh fetch coverage is separately available if the first summary fails. A summary is replaced only after non-empty plain text passes output limits and marker checks. A cache hit for the same account, source digest, locale, and selected model skips model generation. Legacy encrypted lead/topic summaries are migrated in memory and replaced after regeneration. Pull-to-refresh always forces a new summary.

## Official references

- [Gmail API scopes](https://developers.google.com/workspace/gmail/api/auth/scopes)
- [Gmail message list](https://developers.google.com/workspace/gmail/api/reference/rest/v1/users.messages/list)
- [Gmail message resource](https://developers.google.com/workspace/gmail/api/reference/rest/v1/users.messages)
- [Gmail search and filter syntax](https://developers.google.com/workspace/gmail/api/guides/filtering)
- [Partial API responses](https://developers.google.com/workspace/gmail/api/guides/performance)
- [Android app authorization client](https://developers.google.com/android/reference/com/google/android/gms/auth/api/identity/AuthorizationClient)
- [Android Auto Backup exclusions](https://developer.android.com/identity/data/autobackup)
- [MNN project](https://github.com/alibaba/MNN)
