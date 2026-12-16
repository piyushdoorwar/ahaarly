# Operator checklist

Work that only the operator can do (accounts, consoles, keys, approvals, device checks) and
decisions only the operator can make. Development that does not depend on these continues
from the specs. Secret values never appear here; only names and dates. Items are worked one
at a time, in the order the operator chooses.

Status: Open, In progress, Done.

| # | Item | Needs | Status |
|---|---|---|---|
| 1 | Play developer account: personal account paid and verified, email and phone verified, trader status declared (2026-12-16). Dormant-account notice (act by 11 Feb 2027) clears when an app is published or updated on a Play track; ask Play support whether an internal-track release counts. | 23, PL-09 | Done, except the dormant notice (see 3 to 5) |
| 2 | Ahaarly app in Play Console: draft exists (`com.piyushdoorwar.ahaarly`). Enrol the existing release key as Play app signing key (PL-09, irreversible). Per-app trader confirmation and Terms of Service link on the App content page. | 23 PL-09 | In progress |
| 3 | Upload keystore: run `scripts/create_upload_keystore.sh`; set the four upload secrets (RL-06, RL-14) | 11 | Open |
| 4 | Play service account with release rights; set `AHAARLY_PLAY_SERVICE_ACCOUNT_JSON` in the `production` environment (PL-10) | 23 | Open |
| 5 | Set missing release secret `AHAARLY_ADMIN_AI_KEY_ENCRYPTION_KEY` (`scripts/release_secrets.py` reports it missing 2026-12-16) | 11 RL-07a, 18 PB-07 | Open |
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
