# Incoming calls and regional matching

The active profile selects either one local numbering plan or both UAE and mainland China. Preserve the existing region as the editor default. The [screening callback](https://developer.android.com/reference/android/telecom/CallScreeningService#onScreenCall(android.telecom.Call.Details)) does not guarantee a SIM account. Use explicit international numbers first. For national input in dual mode, accept a unique Android E.164 interpretation. Defer uncertain calls without querying a provider. Offer region selection for ambiguous history actions.

Keep two timelines separate. Read all retained incoming [Android call log](https://developer.android.com/reference/android/provider/CallLog.Calls) entries on the history screen with optional [READ_CALL_LOG](https://developer.android.com/reference/android/Manifest.permission#READ_CALL_LOG). Do not modify the system log. Keep the last 100 screening decisions in app-private storage, with available full numbers going forward. Preserve legacy summaries without reconstructing numbers from suffixes. Only local events can be cleared. Do not pass history to network services.

Actions toggle exact international entries in active libraries. Switching lists removes opposite exact entries in the same update. Never rewrite wildcard rules or enable a dormant library. Show shared consequences before editing another profile's rules. Contact and allow-list precedence continue to apply.

Verify migration, unavailable permissions, both regional formats, repeated calls, hidden numbers, outgoing exclusion, list transitions and persistence. Check the existing signed APK upgrade path.
