---
name: Hardware test report
about: Record a USB cable or radio test on physical hardware
title: "Test: "
labels: hardware-test
assignees: ""
---

## Setup

- Android device and model:
- Android version and API level:
- App version or commit:
- USB programmer cable model and chipset (VID:PID):
- Radio model and firmware (if applicable):
- OTG adapter or splitter setup:
- Known-good radio backup made before any write test? (yes/no/path):

## Test performed

- Test type: (enumeration / permission / transport open / loopback / radio read / radio write / other)
- Steps:
- Expected result:
- Actual result:

## Outcome

- [ ] Pass
- [ ] Fail
- [ ] Blocked

Do not retry a failed write blindly. Preserve the error details and confirm the
known-good backup before trying again.

## Evidence

Attach logs, screenshots, hex dumps, or image captures. Remove personal
configuration data before committing fixtures to the repository.

## Follow-up

Link any bug or follow-up issue created from this test.
