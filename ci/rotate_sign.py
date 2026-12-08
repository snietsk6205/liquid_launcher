#!/usr/bin/env python3
"""Signs the release APK again with the private key, through Android's key rotation (D222).

Gradle signs every build with the old key, which is committed (D19) and so public now that the repository is. This
script, run by CI after Gradle, signs the APK again through key rotation. With minSdk 33 apksigner writes one APK
Signature Scheme v3 block (checked on a test key, 2026-12-08):

- its signer is the private key (the four SIGNING_* secrets, the same as Liquid Vault's, Vault D4);
- it carries a lineage, signed by the old key, that proves the old key handed over to the private one, so a phone with
  an old-key build accepts the update and keeps its data (the old key keeps the "installed data" capability);
- the old key loses its "rollback" capability in that lineage, so once the phone has a rotated build, an APK signed
  only with the public key can no longer replace it.

Without the secrets nothing changes: the APK keeps the public key and the step says so (signed=false), and the release
job refuses to publish. Usage: rotate_sign.py <apk>. Prints what it did; writes signed=true|false to $GITHUB_OUTPUT.
"""
import base64
import glob
import os
import subprocess
import sys
import tempfile

OLD_KEYSTORE = "keystore/liquid-launcher.jks"
OLD_ALIAS = "liquid"


def output(name: str, value: str) -> None:
    path = os.environ.get("GITHUB_OUTPUT")
    if path:
        with open(path, "a") as f:
            f.write(f"{name}={value}\n")


def apksigner() -> str:
    home = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or "/usr/local/lib/android/sdk"
    tools = sorted(glob.glob(os.path.join(home, "build-tools", "*", "apksigner")))
    if not tools:
        sys.exit(f"apksigner not found under {home}/build-tools")
    return tools[-1]


def run(args: list[str]) -> str:
    result = subprocess.run(args, capture_output=True, text=True)
    if result.returncode != 0:
        print(result.stdout)
        print(result.stderr, file=sys.stderr)
        sys.exit(f"failed: {' '.join(a for a in args if not a.startswith('pass:'))}")
    return result.stdout


def main() -> None:
    if len(sys.argv) != 2:
        sys.exit("usage: rotate_sign.py <apk>")
    apk = sys.argv[1]
    keystore = os.environ.get("KEYSTORE_B64", "").strip()
    needed = ["STORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD"]
    missing = [n for n in needed if not os.environ.get(n)] + ([] if keystore else ["KEYSTORE_B64"])
    if missing:
        print("The signing secrets are missing (" + ", ".join(missing) + "): the APK keeps the public key (D222).")
        output("signed", "false")
        return
    if not os.environ.get("OLD_PASSWORD"):
        sys.exit("OLD_PASSWORD (the committed key's password) is not set")

    signer = apksigner()
    with tempfile.TemporaryDirectory() as tmp:
        new_ks = os.path.join(tmp, "private.jks")
        with open(new_ks, "wb") as f:
            f.write(base64.b64decode(keystore))
        lineage = os.path.join(tmp, "lineage.bin")
        old = ["--ks", OLD_KEYSTORE, "--ks-key-alias", OLD_ALIAS, "--ks-pass", "env:OLD_PASSWORD", "--key-pass", "env:OLD_PASSWORD"]
        new = ["--ks", new_ks, "--ks-key-alias", os.environ["KEY_ALIAS"], "--ks-pass", "env:STORE_PASSWORD", "--key-pass", "env:KEY_PASSWORD"]
        # The proof that the old key hands over to the private one. The old key keeps what an update needs (its data,
        # permissions) but not rollback: a build signed with the public key alone cannot replace a rotated one.
        run([signer, "rotate", "--out", lineage, "--old-signer", *old, "--set-rollback", "false", "--new-signer", *new])
        signed = os.path.join(tmp, "signed.apk")
        run([signer, "sign", *old, "--next-signer", *new, "--lineage", lineage, "--out", signed, apk])
        report = run([signer, "verify", "--verbose", "--print-certs", signed])
        os.replace(signed, apk)
    shown = [line for line in report.splitlines() if "Verified using" in line or "SHA-256 digest" in line or "Number of signers" in line]
    print("Signed with key rotation, old key -> private key:")
    print("\n".join(shown))
    output("signed", "true")


if __name__ == "__main__":
    main()
