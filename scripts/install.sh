#!/usr/bin/env sh
# CraftKit installer (macOS / Linux / Git Bash).
# Builds CraftKit from source, installs it into the local Maven repository (~/.m2)
# and copies the `craftkit` CLI to $CRAFTKIT_HOME/cli (default ~/.craftkit/cli).
#
#   curl -fsSL https://raw.githubusercontent.com/kagemorikosame/craftkit/main/scripts/install.sh | sh
#   CRAFTKIT_VERSION=v0.5.0 sh install.sh
set -eu

VERSION="${CRAFTKIT_VERSION:-v0.5.0}"
HOME_DIR="${CRAFTKIT_HOME:-$HOME/.craftkit}"
REPO="${CRAFTKIT_REPO:-https://github.com/kagemorikosame/craftkit.git}"
SRC="$HOME_DIR/src"

command -v git >/dev/null 2>&1 || { echo "error: git is required" >&2; exit 1; }
# CraftKit 0.4.x targets Minecraft 1.21.11 / JDK 21; 0.5+ targets Minecraft 26.x / JDK 25.
case "$VERSION" in v0.4.*|0.4.*) JAVA_REQUIRED=21 ;; *) JAVA_REQUIRED=25 ;; esac
command -v java >/dev/null 2>&1 || { echo "error: JDK $JAVA_REQUIRED+ is required (java not found)" >&2; exit 1; }
JAVA_MAJOR=$(java -XshowSettings:properties -version 2>&1 | sed -n 's/^ *java.specification.version = //p')
if [ "${JAVA_MAJOR%%.*}" -lt "$JAVA_REQUIRED" ] 2>/dev/null; then
  echo "error: CraftKit $VERSION requires JDK $JAVA_REQUIRED+ (found $JAVA_MAJOR)" >&2; exit 1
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
