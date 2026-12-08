# VPN Connection Guide

This guide covers GlobalConnect, the company VPN client used for remote access to internal systems.

## VPN disconnects every few minutes

Frequent disconnects are usually caused by an outdated client or by the power-saving mode of the Wi-Fi adapter.

1. Check the client version under Help > About. Version 6.2 or later is required.
2. Update the client from the Software Center if it is older, then restart the laptop.
3. In Device Manager, open the Wi-Fi adapter, choose Power Management and clear "Allow the computer to turn off this device to save power".
4. Switch the VPN protocol from UDP to TCP under Settings > Connection if the problem continues on hotel or home networks.
5. If it still drops, collect the log with Help > Export diagnostics and attach it to the ticket.

## VPN authentication failed

Error 691 or "authentication failed" means the gateway rejected the sign-in.

1. Confirm that you can sign in to the employee portal with the same password.
2. Approve the MFA prompt within 60 seconds. Expired prompts count as failed attempts.
3. After five failed attempts the account is locked for 15 minutes. Wait, or contact the service desk.

## Cannot reach internal sites while connected

If the VPN shows as connected but internal sites do not open, the DNS cache is usually stale.

1. Open a command prompt and run `ipconfig /flushdns`.
2. Disconnect and reconnect the VPN.
3. Check that the DNS server shown by `ipconfig /all` starts with 10.20.
