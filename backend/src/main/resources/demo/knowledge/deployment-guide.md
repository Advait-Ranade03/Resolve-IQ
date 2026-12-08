# Deployment and Rollback Guide

Audience: engineering teams and platform support.

## Pipeline fails at the image push step

The message "denied: requested access to the resource is denied" means the registry token of the pipeline has expired.

1. Open the pipeline's settings and check the expiry date of the credential REGISTRY_TOKEN.
2. Request a new token from platform engineering. Tokens are valid for 90 days.
3. Run the failed job again. A full pipeline run is not needed.

## Pods crash after a deployment

1. Read the log of the previous container with `kubectl logs --previous`.
2. Compare the environment variables with the last working release. A missing variable is the most frequent cause.
3. Check the readiness probe path if the pod runs but never becomes ready.

## Roll back a release

1. Inform the service owner and the on-call channel.
2. Open the release in the deployment portal and choose "Roll back to previous".
3. Watch the error rate for 15 minutes.
4. Database migrations are not rolled back automatically. Contact the database team if the release contained one.

## Deployment windows

Production deployments are allowed Monday to Thursday from 09:00 to 16:00 UTC. Emergency fixes need approval by the duty manager.
