# Source research · 2026-12-31

Independent implementation. No third-party app code or blacklist data copied into the APK.

| Source | Finding | Decision |
| --- | --- | --- |
| [SpamBlocker](https://github.com/aj3423/SpamBlocker) | MIT. Separates local rules, spam databases and instant queries. | Useful reference for offline-first evaluation. |
| [PhoneBlock](https://github.com/haumacher/phoneblock) | GPL-3.0 code. [API](https://github.com/haumacher/phoneblock/blob/master/INTEGRATIONS.md) offers full and incremental offline data plus prefix lookup. | Optional provider. Repository license does not establish rights to redistribute data. Registration, a token and regional measurements remain outstanding. |
| [OpenCallShield](https://github.com/jhonsu01/OpenCallShield/blob/59e149fcd9cc019f9de6eabaa527ad0506c4dd72/spam_numbers.json) | 1,115 entries, only 45 starting with +, zero explicit +971 and zero explicit +86. | Useful synchronization reference, unsuitable as a verified regional feed. |
| [Oros42](https://github.com/Oros42/phone-blacklist/blob/02bb0dadb073edd4ed89ded111be704b78942a93/blacklist.csv) | Unlicense. 24 entries, 20 international, zero explicit +971 or +86. | No bundled data. |
| [BanHarassment](https://github.com/vlongen/BanHarassment) | Broad Chinese number-range lists may also block couriers, food delivery and drivers. | No blanket defaults. |
| [Juhe 511](https://www.juhe.cn/docs/api/id/511) | Chinese reputation labels and counts require a full-number lookup and credentials. | Excluded from default data path. |
| [UAE reports](https://spamcalls.net/en/country-code/971) | Public reports do not establish a licensed bulk interface. | No scraping. |

Counts refer to the pinned files and explicit international prefixes only. They do not identify the country of unqualified numbers. Data coverage and hit rates in either country are not established.

[Android screening contract](https://developer.android.com/reference/android/telecom/CallScreeningService) · [System modes](https://support.google.com/android/answer/9069335) · [Blood targets](https://github.com/anomalyco/blood/blob/dev/docs/targets.md)
