#!/bin/bash
# Tests the installers and scripts on a PC with a fake /vendor. Needs busybox, a JDK and the stock files of your own phone:
#   tests/run.sh STOCK    where STOCK/lib/... and STOCK/camera/... are copies from /vendor
set -u
HERE=$(cd "$(dirname "$0")" && pwd); STOCK=$(cd "${1:?usage: tests/run.sh STOCK}" && pwd); T=$(mktemp -d); trap 'rm -rf "$T"' EXIT; cd "$T"
FAIL=0; ok() { if [ "$2" = "$3" ]; then echo "ok   $1"; else echo "FAIL $1: got '$2', expected '$3'"; FAIL=1; fi; }
sha() { sha256sum "$1" | cut -d' ' -f1; }
cat > stub.sh <<'S'
getprop() { echo "${DEV:-maple_dsds}"; }
abort() { echo "ABORT $1"; exit 1; }
ui_print() { echo "$1"; }
set_perm() { [ -f "$1" ] || { echo "MISSING $1"; exit 9; }; }
set_perm_recursive() { :; }
S
new() { rm -rf v m old; cp -r "$STOCK" v; mkdir m; (cd m && unzip -q "$HERE/../dist/$1"); }
ins() { (cat stub.sh; sed "s#^VENDOR=.*#VENDOR=$T/v#; s#^OLD=.*#OLD=$T/old#" m/customize.sh) > run.sh; MODPATH=$T/m busybox ash run.sh > log 2>&1; echo $?; }

RAW="lib/libexcal_system.so:068b58da4d2003bf4f04bfc63f130a19477f0cb7812d8532c5404dc9aab4d135
lib/camera/libexcal_req_ctrl_plugin.so:769f35e3b56f2c2c48596c6b676f1fca2a106f483860c15e97be75ba5f4834d1
lib/camera/libexcal_hal_ctrl_plugin.so:cc69875c5ce9aaf94843b65385d37348362c6aaa070ff13698ef4fca80a0cbe9"
rawok() { n=0; for x in $RAW; do [ "$(sha m/system/vendor/${x%%:*})" = "${x##*:}" ] && n=$((n+1)); done; echo $n; }
new xzp-raw-magisk.zip; ok "raw: installs" "$(ins)" 0; ok "raw: 3 patched files are exact" "$(rawok)" 3
for x in $RAW; do cp "m/system/vendor/${x%%:*}" "p_$(basename ${x%%:*})"; done
new xzp-raw-magisk.zip; for x in $RAW; do cp "p_$(basename ${x%%:*})" "v/${x%%:*}"; done
ok "raw: installs over itself" "$(ins)" 0; ok "raw: 3 files still exact" "$(rawok)" 3
new xzp-raw-magisk.zip; printf x >> v/lib/camera/libexcal_hal_ctrl_plugin.so; ok "raw: refuses another ROM" "$(ins)" 1
new xzp-raw-magisk.zip; ok "raw: refuses another phone" "$(DEV=poplar ins)" 1

F=$(unzip -p "$HERE/../dist/xzp-tune-magisk.zip" sums.txt | cut -d' ' -f2)
same() { n=0; for f in $F; do cmp -s "$1/$f" "$2/$f" && n=$((n+1)); done; echo $n; }
new xzp-tune-magisk.zip; ok "jpeg: installs" "$(ins)" 0; ok "jpeg: stock copies" "$(same m/sony v/camera)" 6; ok "jpeg: active = stock" "$(same m/system/vendor/camera v/camera)" 6
mkdir c out orig; for f in $F; do mkdir -p orig/${f%/*}; cp "$STOCK/camera/$f" orig/$f; done
javac -d c "$HERE"/../app/src/local/xzp/tune/{Param,Scripts}.java "$HERE/LogicTest.java" || exit 1
java -cp c local.xzp.tune.LogicTest orig out > lt; ok "app: byte logic" "$? $(grep -c ^ok lt)" "0 24"
gen() { java -cp c local.xzp.tune.LogicTest "$T/m" "$T/v" "$@"; }
mkdir bin; printf '#!/bin/sh\n:\n' | tee bin/am bin/setprop bin/sleep > /dev/null; printf '#!/bin/sh\necho "Number of camera devices: ${CAMS:-2}"\n' > bin/dumpsys; chmod +x bin/*
sh_() { PATH=$T/bin:$PATH busybox ash -c "$1" > log 2>&1; echo $?; }
link() { for f in $F; do ln -f m/system/vendor/camera/$f v/camera/$f; done; }
put() { for s in SOI20BS2 SEM13BS1; do for f in asf_lin nree abf; do cp out/$s.$f.40 m/new_${s}_$f; done; done; }
is40() { n=0; for s in SOI20BS2 SEM13BS1; do for f in asf_lin nree abf; do cmp -s out/$s.$f.40 v/camera/$s/hal_ctrl_platform_$f.dat && n=$((n+1)); done; done; echo $n; }
link; put; ok "app: module found" "$(sh_ "$(gen check)")" 0; ok "app: apply" "$(sh_ "$(gen apply custom)")" 0; ok "app: 6 new files active" "$(is40)" 6
# update of an active module with changed values
mkdir k; mv v m k/; new xzp-tune-magisk.zip; rm -rf v; mv k/v v; mv k/m old
ok "jpeg: update" "$(ins)" 0; ok "jpeg: values kept" "$(same m/system/vendor/camera v/camera)" 6; ok "jpeg: stock kept" "$(same m/sony orig)" 6; ok "jpeg: marked custom" "$(grep -c 'description=\[custom\]' m/module.prop)" 1
link; VENDOR=$T/v PATH=$T/bin:$PATH busybox ash m/action.sh > log; ok "jpeg: Action restores stock" "$? $(same v/camera orig)" "0 6"
put; rm m/new_SEM13BS1_abf; ok "app: failed write" "$(sh_ "$(gen apply custom)")" 5; ok "app: ... is undone" "$(same v/camera orig)" 6
put; ok "app: cameras missing" "$(CAMS=0 sh_ "$(gen apply custom)")" 6
new xzp-tune-magisk.zip; printf x >> v/camera/SOI20BS2/hal_ctrl_platform_nree.dat; ok "jpeg: refuses another ROM" "$(ins)" 1
# damaged stock copy in the installed module
new xzp-tune-magisk.zip; ins > /dev/null; mv m old; mkdir m; (cd m && unzip -q "$HERE/../dist/xzp-tune-magisk.zip"); f=SOI20BS2/hal_ctrl_platform_nree.dat
printf x > old/sony/$f; printf y >> old/system/vendor/camera/$f; ln -f old/system/vendor/camera/$f v/camera/$f; ok "jpeg: refuses a damaged old module" "$(ins)" 1
exit $FAIL
