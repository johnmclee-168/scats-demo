# Post-incident note: region R02 link-loss drill

> John Lee SCATS Demo is a personal learning project using synthetic data. It is not affiliated with Transport for NSW.

| | |
| --- | --- |
| Date | 2026-12-10 |
| Environment | local Docker Compose |
| Severity | drill |
| Duration | 45 s link loss; ~35 s to detect; recovered when the window ended |

## What happened
`scripts/drill-link-loss R02 45` told the simulator to stop region R02's heartbeats for 45 s and to buffer its detector counts. The status processor detected the silence, switched all 40 R02 sites to FLEXILINK, opened LINK_LOST alerts and marked the region LINK_LOST. When the window ended the buffered counts arrived late, heartbeats resumed, the sites returned to MASTERLINK and all 40 alerts closed.

## Timeline (relative)
| Time | Event |
| --- | --- |
| t+0 s | Drill starts; R02 heartbeats stop |
| t+35 s | 40 sites FLEXILINK, region LINK_LOST, 40 alerts open (30 s threshold + ≤ 5 s check interval) |
| t+45 s | Window ends; buffered events released late |
| t+~60 s | All 40 sites MASTERLINK, region UP; alerts closed (average open time 20 s in the database) |

## Detection
The status processor's wall-clock punctuator (every 5 s) fired 30–35 s after the last heartbeat, as designed. The UI showed FLEXILINK as text and announced the alerts (verified by E2E-09).

## Impact
None outside the drill: late counts were merged into their original minutes (eventTime guard and eventId dedupe), so no counts were lost or doubled (E2E-05 covers the same rules).

## What went well / what didn't
- Went well: detection within the documented bound; region state derived from site states; recovery needed no manual step.
- Didn't: the first run of the drill script failed on macOS bash 3.2 (empty array under `set -u`); fixed before the drill was repeated.

## Actions
| Action | Owner | Due |
| --- | --- | --- |
| Alarm on `heartbeat age > 30 s` in CloudWatch (deploy-demo) | John | deploy-demo |
| Consider a shorter threshold for demos (15 s) to make the drill quicker to watch | John | optional |
