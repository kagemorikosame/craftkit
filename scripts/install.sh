#!/usr/bin/env sh
# CraftKit installer (macOS / Linux / Git Bash).
# Builds CraftKit from source, installs it into the local Maven repository (~/.m2)
# and copies the `craftkit` CLI to $CRAFTKIT_HOME/cli (default ~/.craftkit/cli).
#
#   curl -fsSL https://raw.githubusercontent.com/kagemorikosame/craftkit/main/scripts/install.sh | sh
#   CRAFTKIT_VERSION=v0.4.3 sh install.sh
set -eu

VERSION="${CRAFTKIT_VERSION:-v0.4.3}"
HOME_DIR="${CRAFTKIT_HOME:-$HOME/.craftkit}"
REPO="${CRAFTKIT_REPO:-https://github.com/kagemorikosame/craftkit.git}"
SRC="$HOME_DIR/src"

command -v git >/dev/null 2>&1 || { echo "error: git is required" >&2; exit 1; }
command -v java >/dev/null 2>&1 || { echo "error: JDK 21+ is required (java not found)" >&2; exit 1; }
JAVA_MAJOR=$(java -XshowSettings:properties -version 2>&1 | sed -n 's/^ *java.specification.version = //p')
if [ "${JAVA_MAJOR%%.*}" -lt 21 ] 2>/dev/null; then
  echo "error: JDK 21+ is required (found $JAVA_MAJOR)" >&2; exit 1
fi

mkdir -p "$HOME_DIR"
if [ -d "$SRC/.git" ]; then
  echo "Updating CraftKit sources ($VERSION)..."
  git -C "$SRC" fetch --quiet --tags origin
  git -C "$SRC" checkout --quiet "$VERSION"
else
  echo "Downloading CraftKit $VERSION..."
  git -c advice.detachedHead=false clone --quiet --branch "$VERSION" --depth 1 "$REPO" "$SRC"
fi

echo "Building and installing into ~/.m2 (first run downloads Gradle and dependencies)..."
(cd "$SRC" && sh ./gradlew --quiet publishToMavenLocal :cli:installDist)

rm -rf "$HOME_DIR/cli"
cp -R "$SRC/cli/build/install/craftkit" "$HOME_DIR/cli"
chmod +x "$HOME_DIR/cli/bin/craftkit"

echo ""
echo "CraftKit $VERSION installed."
echo "Add the CLI to your PATH (e.g. in ~/.bashrc or ~/.zshrc):"
echo "  export PATH=\"$HOME_DIR/cli/bin:\$PATH\""
echo "Then run: craftkit doctor"
