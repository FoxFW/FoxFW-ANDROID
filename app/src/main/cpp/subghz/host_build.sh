#!/bin/bash
# Host validation (gcc) that the vendored native decoder module compiles self-contained.
# Usage: host_build.sh compile | finish | all   (compile is resumable: skips existing .o)
D="$(cd "$(dirname "$0")" && pwd)"; cd "$D"; V="$D/vendor/lib"
INC="-std=gnu11 -w -include $D/shims/furi.h -include $D/oracle_prefix.h -I$D -I$D/shims -I$D/vendor -Werror=implicit-function-declaration -I$V -I$V/mlib -I$V/toolbox -I$V/flipper_format -I$V/toolbox/stream -I$V/subghz -I$V/subghz/protocols -I$V/subghz/blocks"
export INC D V
cc1(){ [ -f "$D/obj/$2" ] && [ "$D/obj/$2" -nt "$1" ] && return 0; gcc $INC -c -o "$D/obj/$2" "$1" 2>/dev/null || echo "FAIL $2"; }
export -f cc1
phase="${1:-all}"
if [ "$phase" = compile ] || [ "$phase" = all ]; then
  mkdir -p obj
  EXCL=$(printf '%s\n' protocol_items.c raw.c | sort -u)
  echo "$EXCL" > obj/.excl
  { printf '%s\n' "$V"/subghz/protocols/*.c | grep -vFf <(echo "$EXCL" | sed "s|^|$V/subghz/protocols/|") | sed 's/^/P /'
    printf '%s\n' "$V"/subghz/blocks/*.c | sed 's/^/B /'
    for c in manchester_decoder manchester_encoder hex strint; do echo "T $V/toolbox/$c.c"; done
    for c in flipper_format flipper_format_stream; do echo "F $V/flipper_format/$c.c"; done
    for c in stream string_stream; do echo "S $V/toolbox/stream/$c.c"; done
    for c in enc_recon_manchester enc_recon_pwm enc_keeloq enc_alutech_at_4n enc_beninca_arc enc_came_atomo enc_ditec_gol4 enc_faac_slh enc_fiat_v1 enc_fiat_v2 enc_hay21 enc_hyundai_kia_rio enc_jarolift enc_kia_v3_v4 enc_kinggates_stylo_4k enc_nice_flor_s enc_phoenix_v2 enc_porsche_touareg enc_renault_v1 enc_santa_fe enc_scher_khan enc_secplus_v1 enc_secplus_v2 enc_sheriff_cfm enc_somfy_keytis enc_somfy_telis enc_star_line enc_vag; do echo "E $V/subghz/protocols_ext/$c.c"; done
    echo "X $D/shims/core/string.c"; echo "X $D/shims/file_stubs.c"; echo "X $D/env_stubs.c"; echo "X $D/glue.c"; echo "X $D/keeloq_keystore_data.c"; echo "X $D/shims/fox_aes.c"
  } | xargs -P8 -I{} bash -c 'set -- {}; pfx=$1; shift; cc1 "$1" "${pfx}_$(basename "${1%.c}").o"'
  echo "objs: $(ls obj/*.o 2>/dev/null | wc -l)"
fi
if [ "$phase" = finish ] || [ "$phase" = all ]; then
  DEF=$(nm obj/*.o 2>/dev/null | awk '$2 ~ /^[RrDdTtBb]$/ {print $3}' | sort -u)
  NAMES=$(grep -oE '&subghz_protocol_[A-Za-z0-9_]+' "$V/subghz/protocols/protocol_items.c" | sed 's/&//' | sort -u)
  { echo '#include "common_tool.h"'; n=0; DD=""; E="";
    for s in $NAMES; do if echo "$DEF" | grep -qx "$s"; then DD="$DD\nextern const SubGhzProtocol $s;"; E="$E\n&$s,"; n=$((n+1)); fi; done
    printf "$DD\n"; echo "const SubGhzProtocol* oracle_tbl[] = {"; printf "$E\n"; echo "};"; echo "const int oracle_n = $n;"; } > table_gen.c
  echo "table protocols: $(grep -c '^&subghz_protocol' table_gen.c) of 168"
  cc1 "$D/table_gen.c" "z_table_gen.o"; cc1 "$D/decode_core.c" "z_decode_core.o"
  gcc $INC -c -o obj/z_test_main.o test_main.c 2>&1 | head -3
  echo "LINK undefined:"; gcc -o host_test obj/*.o -lm 2>&1 | grep -i "undefined reference" | sed 's/.*undefined reference to //' | sort -u | head -30
  echo "built: $(ls host_test 2>/dev/null || echo NO)"
fi
