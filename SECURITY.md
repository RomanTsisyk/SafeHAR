# Security

## Report a vulnerability or a masking leak

1. Open the **Security** tab of this repository.
2. Click **Report a vulnerability**. This is GitHub's private vulnerability reporting.
3. Describe the problem and the steps to repeat it.

Never post real tokens, cookies, passwords or personal data in a public issue or in a HAR.
Use made-up values.

## In scope

- Masking leaks: a secret stays readable in a saved HAR.
- Files written readable by other users.
- The phone left with a proxy set after SafeHAR stops.
- The CA key (exposure or unsafe storage).

## Out of scope

- Apps that do not trust the user CA.
- Phone numbers that are not under a phone, mobile or msisdn key.
  This is a documented limit. See [What is not masked](docs/en/masking.md#not-masked).

## Supported versions

| Version | Supported |
|---|---|
| 0.2.x | Yes |
