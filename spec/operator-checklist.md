# Operator checklist

Work that only the operator can do (accounts, consoles, keys, approvals, device checks) and
decisions only the operator can make. Development that does not depend on these continues
from the specs. Secret values never appear here; only names and dates. Items are worked one
at a time, in the order the operator chooses.

Status: Open, In progress, Done.

| # | Item | Needs | Status |
|---|---|---|---|
| 1 | Play developer account: personal account paid and verified, email and phone verified, trader status declared (2026-12-16). Dormant-account notice (act by 11 Feb 2027) clears when an app is published or updated on a Play track; ask Play support whether an internal-track release counts. | 23, PL-09 | Done, except the dormant notice (see 3 to 5) |
| 2 | Ahaarly app in Play Console: draft exists (`com.piyushdoorwar.ahaarly`). Play app signing key is the existing release key (fingerprints matched 2026-12-16). Still to do: per-app trader confirmation and Terms of Service link on the App content page. | 23 PL-09 | In progress (signing done) |
| 3 | Upload key: `ahaarly-upload` created and its four secrets exist in the repository. Play had registered the release key as the upload key too; a reset to the `ahaarly-upload` certificate was requested 2026-12-16 and becomes valid 18 Dec 2026 12:25. Then confirm the Upload key card shows the `ahaarly-upload` SHA-256. | 11 RL-06, 23 PL-09 | In progress (waiting on Play) |
| 4 | Play service account: `AHAARLY_PLAY_SERVICE_ACCOUNT_JSON` exists in the `production` environment (name only checked). Not yet verified: the account is invited in Play Console with release rights for Ahaarly only. | 23 PL-10 | In progress (verify access) |
| 5 | Release secret `AHAARLY_ADMIN_AI_KEY_ENCRYPTION_KEY` set in the `production` environment 2026-12-16; `scripts/release_secrets.py` reports all 11 secrets set. | 11 RL-07a, 18 PB-07 | Done |
| 6 | Google OAuth consent screen brand verification and `piyushdoorwar.com` in Search Console (PL-06) | 23 | Open |
| 7 | Play payments profile; PAN, bank details, GST position (HA-57, HA-Q1) | 24 | Open |
| 8 | Dedicated Anthropic workspace, hosted AI key and monthly spend limit; key entered in `/admin` only (HA-30) | 24 | Open |
| 9 | Provisioning path for VM secrets `HostedAi:KeyEncryptionKey` and `HostedAi:VoucherPepper`: not described in 18 PB-07; spec change, then generate | 24, 18 | Open (spec gap) |
| 10 | HA-Q2: free credits for beta users | 24 | Open |
| 11 | Vouchers to create: reviewer voucher and tester vouchers (HA-44) | 24 | Open |
| 12 | HA-Q1, HA-Q3, HA-Q4: pack prices with a CA's GST view, Play policy on expiring credits, record retention | 24 | Open |
| 13 | Terms and privacy wording approved (TM-05, PL-28); lawyer review before production | 12 | Open |
| 14 | Listing text and graphics approved (PL-12..PL-15) | 23 | Open |
| 15 | Drive sync device acceptance, then set DS-24 enforced (`spec/drive-sync-acceptance.json`) | 32 | Open |
| 16 | Nutrition Insights device and TalkBack acceptance; DS-Q1 web client Drive test | 34, 32 | Open |
| 17 | Cloudflare DNS cutover and Access confirmed (PB-08); PostgreSQL restore verified (PB-06); Tunnel health and Grafana alerts (PB-L1, PB-12) | 18, 21 | Open |
| 18 | Recruit at least 12 closed-test testers with the device mix in PL-25 | 23 | Open |

## Dependencies

The dormant-account deadline (11 Feb 2027) makes the first Play upload urgent: 2 to 5 and 15
come first, then 6 and 13 before the closed test.
