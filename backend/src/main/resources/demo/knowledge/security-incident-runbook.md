# Security Incident Runbook

Audience: support engineers. Do not forward this document to employees.

## Compromised account

1. Revoke all active sessions in the identity console under Users > Sessions.
2. Force a password reset and re-register MFA after a video identity check.
3. Review sign-in logs of the last 14 days for unfamiliar locations.
4. Check the mailbox for new forwarding rules and remove any the user did not create.
5. Hand over to the incident manager if data was accessed.

## Suspected malware

1. Isolate the device in the endpoint protection console. Isolation keeps the management channel open.
2. Keep the device powered on for forensic collection.
3. Record the file hash and search for it across all endpoints.
4. Reimage the device only after the security lead has released it.

## Escalation

Incidents affecting more than five accounts or any production server are CRITICAL. Notify the security lead within 15 minutes.
