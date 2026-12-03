#!/usr/bin/env sh
# CraftKit installer (macOS / Linux / Git Bash).
# Builds CraftKit from source, installs it into the local Maven repository (~/.m2)
# and copies the `craftkit` CLI to $CRAFTKIT_HOME/cli (default ~/.craftkit/cli).
# Arguments after `--` are passed to the CLI once it is installed, so one line can
# install CraftKit and create a workspace:
#
#   curl -fsSL https://raw.githubusercontent.com/kagemorikosame/craftkit/main/scripts/install.sh | sh
#   curl -fsSL https://raw.githubusercontent.com/kagemorikosame/craftkit/main/scripts/install.sh | sh -s -- new my-server
#   CRAFTKIT_VERSION=v0.5.0 sh install.sh
#
# If the requested version is already installed the build is skipped (CRAFTKIT_FORCE=1 rebuilds).
set -eu

VERSION="${CRAFTKIT_VERSION:-v0.5.0}"
HOME_DIR="${CRAFTKIT_HOME:-$HOME/.craftkit}"
REPO="${CRAFTKIT_REPO:-https://github.com/kagemorikosame/craftkit.git}"
SRC="$HOME_DIR/src"
CLI="$HOME_DIR/cli/bin/craftkit"
M2_MARKER="$HOME/.m2/repository/io/github/kagemorikosame/craftkit/runtime/${VERSION#v}"

command -v git >/dev/null 2>&1 || { echo "error: git is required" >&2; exit 1; }
# CraftKit 0.4.x targets Minecraft 1.21.11 / JDK 21; 0.5+ targets Minecraft 26.x / JDK 25.
case "$VERSION" in v0.4.*|0.4.*) JAVA_REQUIRED=21 ;; *) JAVA_REQUIRED=25 ;; esac
# Gradle and the craftkit launcher use JAVA_HOME when it is set, so check that JDK.
if [ -n "${JAVA_HOME:-}" ]; then JAVA="$JAVA_HOME/bin/java"; JAVA_FROM="JAVA_HOME=$JAVA_HOME"; else JAVA=java; JAVA_FROM="java on PATH"; fi
command -v "$JAVA" >/dev/null 2>&1 || { echo "error: JDK $JAVA_REQUIRED+ is required ($JAVA_FROM not found)" >&2; exit 1; }
JAVA_MAJOR=$("$JAVA" -XshowSettings:properties -version 2>&1 | sed -n 's/^ *java.specification.version = //p')
if [ "${JAVA_MAJOR%%.*}" -lt "$JAVA_REQUIRED" ] 2>/dev/null; then
  echo "error: CraftKit $VERSION requires JDK $JAVA_REQUIRED+ (found $JAVA_MAJOR via $JAVA_FROM)" >&2; exit 1
fi

installed_version() {
  [ -x "$CLI" ] && [ -d "$M2_MARKER" ] || return 0
  "$CLI" --version 2>/dev/null | sed -n 's/^CraftKit \([^ ]*\).*/\1/p'
}

if [ "${CRAFTKIT_FORCE:-0}" != "1" ] && [ "$(installed_version)" = "${VERSION#v}" ]; then
  echo "CraftKit $VERSION is already installed."
else
  mkdir -p "$HOME_DIR"
  if [ -d "$SRC/.git" ]; then
    echo "Updating CraftKit sources ($VERSION)..."
    git -C "$SRC" fetch --quiet --tags origin
    git -c advice.detachedHead=false -C "$SRC" checkout --quiet "$VERSION"
  else
    echo "Downloading CraftKit $VERSION..."
    git -c advice.detachedHead=false clone --quiet --branch "$VERSION" --depth 1 "$REPO" "$SRC"
  fi

  echo "Building and installing into ~/.m2 (first run downloads Gradle and dependencies)..."
  (cd "$SRC" && sh ./gradlew --quiet publishToMavenLocal :cli:installDist)

  rm -rf "$HOME_DIR/cli"
  cp -R "$SRC/cli/build/install/craftkit" "$HOME_DIR/cli"
  chmod +x "$CLI"
  echo "CraftKit $VERSION installed."
fi

if [ "$#" -gt 0 ]; then
  echo ""
  # With `curl ... | sh` stdin is the script itself; read prompts (e.g. the EULA) from the terminal.
  # Probe in a subshell: a failed redirection on a special built-in would end this shell.
  if [ -t 0 ]; then
    "$CLI" "$@"
  elif (: </dev/tty) 2>/dev/null; then
    "$CLI" "$@" </dev/tty
  else
    "$CLI" "$@" </dev/null
  fi
fi

case ":$PATH:" in
  *":$HOME_DIR/cli/bin:"*) ;;
  *)
    echo ""
    echo "Add the CLI to your PATH (e.g. in ~/.bashrc or ~/.zshrc):"
    echo "  export PATH=\"$HOME_DIR/cli/bin:\$PATH\""
    ;;
esac
[ "$#" -gt 0 ] || echo "Then run: craftkit doctor"
