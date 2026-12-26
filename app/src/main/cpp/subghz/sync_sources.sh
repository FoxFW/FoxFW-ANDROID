#!/bin/bash
# Re-vendor the firmware Sub-GHz decoder sources into cpp/subghz/vendor/ from FoxFW.
# Run when the firmware decoders change, then ./host_build.sh all to re-validate + regenerate table_gen.c.
R="${1:-$HOME/mnt/FoxFW}"; D="$(cd "$(dirname "$0")" && pwd)"
rm -rf "$D/vendor/lib"; mkdir -p "$D/vendor/lib"
cp -r "$R/lib/subghz" "$R/lib/toolbox" "$R/lib/flipper_format" "$R/lib/mlib" "$D/vendor/lib/"
echo "re-vendored subghz/toolbox/flipper_format/mlib from $R"
