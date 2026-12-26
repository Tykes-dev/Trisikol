#!/bin/sh
set -eu
umask 077
# Hosting secret FILE preferred. Alternatively supply the PEM as a backend-only secret.
task_ca_file=${AIVEN_CA_FILE:-/run/secrets/aiven-ca.pem}
task_tls_dir=$(mktemp -d /tmp/trisikol-tls.XXXXXX)
if [ -n "${AIVEN_CA_PEM:-}" ]; then
    task_ca_file="$task_tls_dir/ca.pem"
    printf '%s\n' "$AIVEN_CA_PEM" > "$task_ca_file"
fi
if [ ! -r "$task_ca_file" ]; then
    echo 'Missing Aiven CA certificate. Set AIVEN_CA_FILE or the backend-only AIVEN_CA_PEM secret.' >&2
    exit 1
fi
# Certificate-only truststore; its integrity password is not a database/app credential.
if ! keytool -importcert -noprompt -alias aiven -file "$task_ca_file" -keystore "$task_tls_dir/aiven.p12" -storetype PKCS12 -storepass certificate-only >/dev/null 2>&1; then
    echo 'Aiven CA import failed. Check the configured PEM certificate.' >&2
    exit 1
fi
export TRISIKOL_AIVEN_TRUSTSTORE_URL="file:$task_tls_dir/aiven.p12"
export TRISIKOL_AIVEN_TRUSTSTORE_PASSWORD=certificate-only
unset AIVEN_CA_PEM
exec java -jar /app/app.jar --spring.profiles.active=production
