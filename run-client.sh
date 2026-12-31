#!/usr/bin/env bash
# Glory Forge development client launcher for Linux / macOS.
#
# Detects JDK 21, keeps Gradle working when the project or cache path contains
# non-ASCII characters, and can download a JDK 21 from Adoptium when missing.
# Run ./run-client.sh --help for options.

SCRIPT_DIR="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"
PROJECT_ROOT="$SCRIPT_DIR"

case "$(uname -s 2>/dev/null || echo unknown)" in
  MINGW*|MSYS*|CYGWIN*)
    echo "[GloryForge] Windows detected: use run-client.bat instead." >&2
    exit 1
    ;;
esac

usage() {
  cat <<'EOF'
Glory Forge development client launcher (NeoForge 1.21.1)

Usage:
  ./run-client.sh [options] [-- Gradle options...]

Options:
  --java <dir|java>   Use this JDK 21 (install directory or java binary)
  --no-download       Do not download JDK 21 automatically when missing
  --dry-run           Print the resolved environment and exit
  --no-pause          Accepted for symmetry with run-client.bat
  -h, --help          Show this help

Environment:
  GLORY_JAVA_HOME     Preferred JDK 21 location
  GLORY_JDK_URL       Override the JDK 21 download URL (.tar.gz)
  GRADLE_USER_HOME    Gradle cache directory (made ASCII-safe if needed)
EOF
}

JAVA_ARG="${GLORY_JAVA_HOME:-}"
NO_DOWNLOAD=0
DRY_RUN=0
EXTRA=()

while [ $# -gt 0 ]; do
  case "$1" in
    -h|--help) usage; exit 0 ;;
    --java)
      if [ $# -lt 2 ]; then echo "[GloryForge] --java requires a path" >&2; exit 2; fi
      JAVA_ARG="$2"; shift 2 ;;
    --java=*) JAVA_ARG="${1#*=}"; shift ;;
    --no-download) NO_DOWNLOAD=1; shift ;;
    --dry-run) DRY_RUN=1; shift ;;
    --no-pause) shift ;;
    --) shift; while [ $# -gt 0 ]; do EXTRA+=("$1"); shift; done ;;
    *) EXTRA+=("$1"); shift ;;
  esac
done

is_ascii() { printf '%s' "$1" | LC_ALL=C grep -q '[^ -~]' && return 1 || return 0; }
hash_key() { printf '%s' "$1" | cksum | awk '{print $1}'; }

CACHE_ROOT="${XDG_CACHE_HOME:-$HOME/.cache}/glory-forge"
mkdir -p "$CACHE_ROOT" 2>/dev/null || true
TMP_ROOT="${TMPDIR:-/tmp}/glory-forge-$(id -u 2>/dev/null || echo 0)"
mkdir -p "$TMP_ROOT" 2>/dev/null || true

# ---- project path: symlink to an ASCII path when needed --------------------
RUN_DIR="$PROJECT_ROOT"
if ! is_ascii "$PROJECT_ROOT"; then
  LINK="$TMP_ROOT/project-$(hash_key "$PROJECT_ROOT")"
  if [ ! -e "$LINK" ]; then ln -s "$PROJECT_ROOT" "$LINK" 2>/dev/null || true; fi
  if [ -e "$LINK" ]; then RUN_DIR="$LINK"; fi
fi

# ---- Gradle user home: symlink/reuse original when its path is non-ASCII --
CURRENT_GUH="${GRADLE_USER_HOME:-$HOME/.gradle}"
GRADLE_HOME_USE="$CURRENT_GUH"
if ! is_ascii "$CURRENT_GUH"; then
  GH_LINK="$TMP_ROOT/gradle-home-$(hash_key "$CURRENT_GUH")"
  if [ ! -e "$GH_LINK" ]; then
    if [ -e "$CURRENT_GUH" ]; then
      ln -s "$CURRENT_GUH" "$GH_LINK" 2>/dev/null || true
    else
      mkdir -p "$GH_LINK" 2>/dev/null || true
    fi
  fi
  if [ -e "$GH_LINK" ]; then GRADLE_HOME_USE="$GH_LINK"; else GRADLE_HOME_USE="$CURRENT_GUH"; fi
fi

# ---- JDK 21 detection -------------------------------------------------------
jdk_major() { "$1" -version 2>&1 | sed -n '1s/.*version "\([0-9][0-9]*\).*/\1/p'; }
jdk_home_ok() { [ -n "$1" ] && [ -x "$1/bin/java" ] && [ "$(jdk_major "$1/bin/java")" = "21" ]; }
home_from_java() {
  "$1" -XshowSettings:properties -version 2>&1 \
    | sed -n 's/^[[:space:]]*java\.home = //p' | head -n 1
}

JDK_HOME=""
if [ -n "$JAVA_ARG" ]; then
  if [ -d "$JAVA_ARG" ] && jdk_home_ok "$JAVA_ARG"; then
    JDK_HOME="$JAVA_ARG"
  elif [ -f "$JAVA_ARG" ] && [ "$(jdk_major "$JAVA_ARG")" = "21" ]; then
    JDK_HOME="$(home_from_java "$JAVA_ARG")"
  else
    echo "[GloryForge] --java is not a Java 21 JDK: $JAVA_ARG" >&2
    exit 2
  fi
fi

if [ -z "$JDK_HOME" ] && [ -n "${JAVA_HOME:-}" ] && jdk_home_ok "$JAVA_HOME"; then
  JDK_HOME="$JAVA_HOME"
fi

if [ -z "$JDK_HOME" ]; then
  JAVA_ON_PATH="$(command -v java 2>/dev/null || true)"
  if [ -n "$JAVA_ON_PATH" ] && [ "$(jdk_major "$JAVA_ON_PATH")" = "21" ]; then
    CAND="$(home_from_java "$JAVA_ON_PATH")"
    if [ -n "$CAND" ] && [ -d "$CAND" ]; then JDK_HOME="$CAND"; fi
  fi
fi

if [ -z "$JDK_HOME" ]; then
  for CAND in \
    /usr/lib/jvm/*21* \
    /usr/lib/jvm/* \
    /Library/Java/JavaVirtualMachines/*/Contents/Home \
    /opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home \
    /opt/homebrew/opt/openjdk/libexec/openjdk.jdk/Contents/Home \
    "$HOME/.sdkman/candidates/java/"*21* \
    "$HOME/.jdks/"*21* \
    "$HOME/.gradle/jdks/"*21* \
    "$CACHE_ROOT/jdk-21/"* \
    "$TMP_ROOT/jdk-21/"*; do
    if [ -d "$CAND" ] && jdk_home_ok "$CAND"; then JDK_HOME="$CAND"; break; fi
  done
fi

# ---- download JDK 21 when missing (unless --no-download) -------------------
if [ -z "$JDK_HOME" ]; then
  if [ "$DRY_RUN" = "1" ]; then
    echo "[GloryForge] JDK 21: not found (would be downloaded automatically)"
  elif [ "$NO_DOWNLOAD" = "1" ]; then
    echo "[GloryForge] JDK 21 was not found." >&2
    echo "  Install it (e.g. sudo apt install openjdk-21-jdk, or brew install openjdk@21)," >&2
    echo "  pass --java /path/to/jdk-21, or set GLORY_JAVA_HOME." >&2
    exit 2
  else
    OS_NAME="linux"
    ARCH_NAME="x64"
    case "$(uname -s)" in Darwin) OS_NAME="mac" ;; esac
    case "$(uname -m)" in
      x86_64|amd64) ARCH_NAME="x64" ;;
      aarch64|arm64) ARCH_NAME="aarch64" ;;
      *) echo "[GloryForge] Unsupported CPU architecture: $(uname -m)" >&2; exit 2 ;;
    esac
    JDK_URL="${GLORY_JDK_URL:-https://api.adoptium.net/v3/binary/latest/21/ga/${OS_NAME}/${ARCH_NAME}/jdk/hotspot/normal/eclipse}"
    JDK_ARCHIVE="$CACHE_ROOT/jdk-21.tar.gz"
    echo "[GloryForge] Downloading JDK 21: $JDK_URL"
    if command -v curl >/dev/null 2>&1; then
      curl -fL --retry 2 -o "$JDK_ARCHIVE.part" "$JDK_URL" || { rm -f "$JDK_ARCHIVE.part"; exit 2; }
    elif command -v wget >/dev/null 2>&1; then
      wget -O "$JDK_ARCHIVE.part" "$JDK_URL" || { rm -f "$JDK_ARCHIVE.part"; exit 2; }
    else
      echo "[GloryForge] curl or wget is required to download JDK 21." >&2
      exit 2
    fi
    mv "$JDK_ARCHIVE.part" "$JDK_ARCHIVE"
    mkdir -p "$CACHE_ROOT/jdk-21"
    tar -xzf "$JDK_ARCHIVE" -C "$CACHE_ROOT/jdk-21" || exit 2
    for CAND in "$CACHE_ROOT/jdk-21/"*/; do
      CAND="${CAND%/}"
      if jdk_home_ok "$CAND"; then JDK_HOME="$CAND"; break; fi
    done
    if [ -z "$JDK_HOME" ]; then
      echo "[GloryForge] JDK 21 was downloaded but its home directory was not found." >&2
      exit 2
    fi
  fi
fi

if [ "$DRY_RUN" = "1" ]; then
  echo "[GloryForge] project     : $PROJECT_ROOT"
  echo "[GloryForge] run dir     : $RUN_DIR"
  echo "[GloryForge] JDK 21      : ${JDK_HOME:-(not found)}"
  echo "[GloryForge] gradle home : $GRADLE_HOME_USE"
  echo "[GloryForge] command     : sh \"$RUN_DIR/gradlew\" runClient --no-configuration-cache ${EXTRA[*]:-}"
  exit 0
fi

# ---- run --------------------------------------------------------------------
export JAVA_HOME="$JDK_HOME"
export PATH="$JDK_HOME/bin:$PATH"
export GRADLE_USER_HOME="$GRADLE_HOME_USE"
if [ -n "${TMPDIR:-}" ] && ! is_ascii "$TMPDIR"; then export TMPDIR="$TMP_ROOT"; fi

echo "[GloryForge] Launching client with JDK: $JDK_HOME"
cd "$RUN_DIR" || exit 1
if [ "${#EXTRA[@]}" -gt 0 ]; then
  sh "$RUN_DIR/gradlew" runClient --no-configuration-cache "${EXTRA[@]}"
else
  sh "$RUN_DIR/gradlew" runClient --no-configuration-cache
fi
exit $?
