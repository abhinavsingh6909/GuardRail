#!/usr/bin/env bash
# Generate official Apache Maven Wrapper scripts, with a pinned distribution checksum.
set -euo pipefail
cd "$(dirname "$0")/.."
version=3.9.9
name="apache-maven-${version}-bin.zip"
url="https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/${version}/${name}"
checksum_url="https://archive.apache.org/dist/maven/maven-3/${version}/binaries/${name}.sha512"
temp="$(mktemp -d)"
trap 'rm -rf "$temp"' EXIT
curl --proto '=https' --tlsv1.2 -fsSL "$url" -o "$temp/$name"
if ! curl --proto '=https' --tlsv1.2 -fsSL "$url.sha512" -o "$temp/checksum"; then
    curl --proto '=https' --tlsv1.2 -fsSL "$checksum_url" -o "$temp/checksum"
fi
expected="$(awk 'NR==1 {print tolower($1)}' "$temp/checksum")"
actual="$(shasum -a 512 "$temp/$name" | awk '{print $1}')"
if [[ ! "$expected" =~ ^[[:xdigit:]]{128}$ ]] || [[ "$expected" != "$actual" ]]; then
    echo "Maven archive SHA-512 verification failed" >&2
    exit 1
fi
sha256="$(shasum -a 256 "$temp/$name" | awk '{print $1}')"
mvn -B -ntp org.apache.maven.plugins:maven-wrapper-plugin:3.3.4:wrapper \
    -Dmaven="$version" -Dtype=only-script -DdistributionSha256Sum="$sha256"
chmod +x mvnw
grep -Fqx "distributionSha256Sum=$sha256" .mvn/wrapper/maven-wrapper.properties
./mvnw --version
