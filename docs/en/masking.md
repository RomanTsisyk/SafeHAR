# Masking

Masking is on by default. Private values are replaced **before** anything is written to disk: the work file and the saved HAR never hold them. Masked values show as `[REDACTED]` (in URLs and URL-encoded form bodies as `REDACTED`).

![A masked login request](../../site/img/screens/04-masked-login-request-light.png "The password, email, Authorization header and device id are masked.")

![A masked login response](../../site/img/screens/05-masked-login-response-light.png "In the response, the token and the email are masked; the other fields stay.")

The rules are the same as in the offline HAR viewer in the source code (`viewer/`); a test checks that both give the same result.

## What is masked {#masked}

### Headers {#headers}

- `Authorization`, `Proxy-Authorization`, `Cookie`, `Set-Cookie` and other known secret headers such as `X-Api-Key`, `X-Auth-Token`, `X-CSRF-Token`, `X-Amz-Security-Token`, `Sec-WebSocket-Protocol`.
- Any header whose name contains `token`, `secret`, `signature`, `api-key`, `apikey`, `authoriz`, `session`, `password` or `credential`, or ends with `-sig`.
- Device and install ids: names with `device-id`, `installation-id`, `install-id`, `channel-id`, `advertising-id`.
- Any header whose name matches a key rule (below).
- For `Bearer`, `Basic`, `Digest` and `Token` values, the scheme stays: `Bearer [REDACTED]`.
- URLs in `Location`, `Referer`, `Content-Location`, `Origin`, `Refresh` and `Link` are masked like URLs.

### Keys in JSON, forms and query strings {#keys}

A key is masked when one word of its name is a rule. `accessToken` is the words `access` and `token`, so it matches `token`. `first_name` also matches `firstname`.

Rules: token, password, passwd, pwd, secret, session, sessionid, sid, auth, authorization, accesstoken, refreshtoken, idtoken, authtoken, clientsecret, clientkey, apikey, cookie, credential(s), signature, sig (whole name only), hmac, nonce, privatekey, otp, verificationcode, pin, passcode, passphrase, pass (whole name only), card, cvv, cvv2, cvc, securitycode, iban, accountnumber, sortcode, email, phone, mobile, msisdn, birth, birthdate, dob, ssn, passport, address, postcode, zip, username, firstname, lastname, surname, fullname, givenname, familyname, deviceid, deviceidentifier, installationid, installid, channelid, advertisingid, jsessionid.

In URL query strings, fragments, matrix parameters and URL-encoded form bodies, the names `key` and `code` are masked too (OAuth and one-time codes). In JSON and in multipart form fields, `code` is not masked.

### Values anywhere {#values}

Wherever they appear (headers, bodies, URLs, error texts):
- JWTs (`eyJ…` with three parts);
- `Bearer`, `Basic` or `Token` followed by a credential;
- email addresses;
- card numbers: 15 or 16 digits that start with 2–6 and pass the Luhn check, also with spaces or dashes between groups of four.

### URLs {#urls}

- query parameters and fragment parameters (`#access_token=…`) by the key rules;
- matrix parameters such as `;jsessionid=…`;
- `user:password@` before the host;
- a path segment that holds a JWT, an email or a card number.

### Bodies {#bodies}

JSON (also JSON inside a JSON string, and repeated keys), URL-encoded forms (also when sent as `text/plain`), multipart forms, NDJSON, server-sent events, Socket.IO frames, and `"key": "value"` pairs in other text such as cut JSON or scripts. All cookie values are masked.

### Binary data {#binary}

In a masked file:
- binary request and response bodies (protobuf, gRPC, compressed data, files) are left out, with the note *Binary body omitted in safe mode (N bytes)*;
- file parts of a multipart upload are replaced by a size note; the other form fields are masked as usual;
- binary WebSocket messages are left out, with a note;
- images, fonts, audio and video in **responses** are **kept**. A binary request body is always left out.

A JSON body that has nothing to mask keeps its original text.

## What is not masked {#not-masked}

> [!WARNING] Masking is a safety net, not a guarantee. Look at the file before you share it.

These stay in the file:
- values under keys with unusual names (for example a token in a field called `blob`);
- phone numbers that are not under a key such as `phone` or `mobile`: there is no pattern for phone numbers;
- names, addresses and other personal data in free text;
- ids in URL paths (for example `/users/8f3a…/orders`);
- IP addresses (the **Server IP** field too), coordinates;
- the host names and paths of every request;
- images, which can show personal data;
- headers that the rules do not name, for example custom tracking headers.

Some values are masked although they are not secret, because their name matches a rule: for example `cardType`, `sessionCount`, `phoneModel` or an `address` field that is not a postal address. This makes the file safer, not wrong. JSON `true`/`false`, `null` and empty values under a matching key are not masked.

## The masking button {#turn-off}

The button in the top bar shows the state:
- **Private data hidden** (green): the next recording is masked;
- **Private data visible** (orange): the next recording is **not** masked.

Turning masking off lasts for **one recording**. When that recording starts, the setting goes back to on; after it stops, the app shows **Masking is on again**. A crash cannot leave it off.

![A recording without masking](../../site/img/screens/13-unmasked-recording-light.png "Masking off: the orange label, and the password and token are visible.")

A file recorded without masking is named `.UNMASKED.har` and its comment says *Private data NOT hidden*. Treat it like a password file. Never attach it to a ticket or a chat.

## Before you share a file {#before-sharing}

1. Share only `.safe.har` files.
2. Open the file (for example in Chrome DevTools or a text editor) and search it for what you know is private: your test user's email, name, phone number, account number.
3. Look at the requests to hosts you do not know.

Each row with a shield in the list had masked values; the **Summary** tab says how many.
