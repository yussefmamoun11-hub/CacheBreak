# Security Policy

## Intended use

CacheBreak is a deliberately vulnerable educational web-cache lab. It is intended for localhost testing, coursework, and controlled demonstrations on systems the operator owns or is explicitly authorized to assess.

## Safe operation

- Keep the default target on the local CacheBreak Origin/Proxy services.
- Do not point the Red Team client at public or third-party targets without explicit authorization.
- Do not expose the intentionally vulnerable mode to an untrusted network.
- Avoid placing credentials, tokens, personal data, or production response bodies in test payloads.
- Keep local evidence reports out of public commits unless they have been reviewed and sanitized.

## Reporting

For a security issue in this repository, open a private report through the repository owner's preferred contact channel. Do not publish secrets or exploit details affecting systems outside this lab.
