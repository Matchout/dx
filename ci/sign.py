"""Stable signing identity for com.dcard.lite. Never change v1 parameters."""
import datetime as dt
import os
import sys
from pathlib import Path
from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization as ser
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.kdf.hkdf import HKDF

os.umask(0o077)
dest = Path(sys.argv[1])
secret = os.environ.pop("SIGNING_KEY")
if len(secret) < 32 or secret.strip() != secret:
    sys.exit("Use at least 32 random characters without surrounding whitespace")
seed = HKDF(hashes.SHA256(), 32, b"com.dcard.lite", b"apk-signing-v1").derive(secret.encode())
key = ec.derive_private_key(int.from_bytes(seed, "big"), ec.SECP256R1())
name = x509.Name([x509.NameAttribute(x509.NameOID.COMMON_NAME, "Dcard Lite")])
cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name)
        .public_key(key.public_key()).serial_number(1)
        .not_valid_before(dt.datetime(2025, 1, 1, tzinfo=dt.timezone.utc))
        .not_valid_after(dt.datetime(2125, 1, 1, tzinfo=dt.timezone.utc))
        .sign(key, hashes.SHA256(), ecdsa_deterministic=True))
(dest / "key.pk8").write_bytes(key.private_bytes(ser.Encoding.DER, ser.PrivateFormat.PKCS8, ser.NoEncryption()))
(dest / "cert.der").write_bytes(cert.public_bytes(ser.Encoding.DER))
