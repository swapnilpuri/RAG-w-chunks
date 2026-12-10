#!/usr/bin/env bash
# Provider host-name blackhole for the CI runner (defence in depth; M1.1-A, AC-M1.4-04; REV-B2A-01).
#
# The test lanes already run in containers with --network none (unit lane) or on an internal Docker
# network (database lane), and the JVM egress guard denies provider hosts. This script only covers the
# runner itself. It sinkholes every provider host name in BOTH address families and then verifies each
# family separately, failing closed.
#
# Why both families (REV-B2A-01): the earlier step wrote an IPv4-only "0.0.0.0" entry. glibc answers a
# family-specific lookup from /etc/hosts only when the file has an entry of that family; otherwise it
# falls through to DNS. `getent hosts` asks for IPv6 first, so on runners whose DNS returns AAAA records
# it got the real provider IPv6 address (run 48491001365, attempt 1) and the check failed. An IPv6-only
# lookup was therefore never blackholed. Writing "::" as well closes that path.
#
# Usage:
#   block-provider-hosts.sh entries            print the /etc/hosts lines (pipe into: sudo tee -a /etc/hosts)
#   block-provider-hosts.sh verify             verify both families with the system resolver (fails closed)
#   block-provider-hosts.sh --self-test        deterministic matrix with an emulated resolver: upstream DNS
#                                              IPv4-only, IPv6-only, dual-stack and none, against dual-stack,
#                                              legacy IPv4-only, IPv6-only, mixed and missing entries
#   block-provider-hosts.sh --glibc-self-test  the same decision against the real glibc resolver; rewrites
#                                              /etc/hosts, so it refuses to run outside a disposable container
#                                              (root, /.dockerenv, RAG_HOSTS_GLIBC_SELFTEST=1, no network)
#
# Lookups: getaddrinfo() per family with no flags (Perl core Socket, from perl-base), plus `getent hosts`
# (gethostbyname2, IPv6 first), the call that exposed the gap. `getent ahostsv4/ahostsv6` are not used:
# they set AI_ADDRCONFIG, so their answers depend on which interfaces the machine has (an IPv4-only runner
# or a --network none container gets no IPv6 or no answer at all), which would make the check
# environment-dependent instead of a statement about the resolver configuration.
#
# No provider request is made: the lookups only consult /etc/hosts and the configured DNS resolver.
set -euo pipefail

PROVIDER_HOSTS="generativelanguage.googleapis.com aiplatform.googleapis.com us-central1-aiplatform.googleapis.com oauth2.googleapis.com"
SINK_V4=0.0.0.0
SINK_V6=::
RESOLVE=${RESOLVE:-system_resolve}

entries() {
  printf '%s %s\n' "$SINK_V4" "$PROVIDER_HOSTS"
  printf '%s %s\n' "$SINK_V6" "$PROVIDER_HOSTS"
}

# system_resolve <inet|inet6|any|hosts> <host>: addresses from the system resolver, one per line.
system_resolve() {
  case $1 in
    hosts) getent hosts "$2" | awk '{print $1}' ;;
    inet | inet6 | any)
      perl -MSocket=:addrinfo,AF_INET,AF_INET6,AF_UNSPEC,SOCK_STREAM -e '
        my %f = (inet => AF_INET, inet6 => AF_INET6, any => AF_UNSPEC);
        my ($err, @r) = getaddrinfo($ARGV[1], "", {family => $f{$ARGV[0]}, socktype => SOCK_STREAM, flags => 0});
        exit 2 if $err;
        for (@r) { my ($e, $h) = getnameinfo($_->{addr}, NI_NUMERICHOST, NIx_NOSERV); print "$h\n" unless $e }' "$1" "$2" ;;
    *) return 2 ;;
  esac
}

# answers <inet|inet6|any|hosts> <host>: the distinct addresses, one per line; empty when unresolved.
answers() {
  { "$RESOLVE" "$1" "$2" 2>/dev/null || true; } | sort -u
}

verify_host() {
  local h=$1 v4 v6 any hosts status=0
  v4=$(answers inet "$h")
  v6=$(answers inet6 "$h")
  any=$(answers any "$h")
  hosts=$(answers hosts "$h")
  echo "$h: ipv4=[$(echo $v4)] ipv6=[$(echo $v6)] any=[$(echo $any)] getent-hosts=[$(echo $hosts)]"
  [ "$v4" = "$SINK_V4" ] || { echo "  FAIL: the IPv4 lookup must return exactly $SINK_V4"; status=1; }
  [ "$v6" = "$SINK_V6" ] || { echo "  FAIL: the IPv6 lookup must return exactly $SINK_V6"; status=1; }
  if [ -z "$any" ] || printf '%s\n' "$any" | grep -vqxF -e "$SINK_V4" -e "$SINK_V6"; then
    echo "  FAIL: the any-family lookup must return only sinkhole addresses"; status=1
  fi
  [ "$hosts" = "$SINK_V6" ] || { echo "  FAIL: getent hosts (IPv6 first) must return exactly $SINK_V6"; status=1; }
  return $status
}

verify() {
  if [ "$RESOLVE" = system_resolve ]; then
    command -v getent >/dev/null 2>&1 && command -v perl >/dev/null 2>&1 && perl -MSocket=:addrinfo -e 1 2>/dev/null \
      || { echo "FAIL: getent and Perl with Socket getaddrinfo are required"; return 1; }
  fi
  local h failed=0
  for h in $PROVIDER_HOSTS; do verify_host "$h" || failed=1; done
  if [ "$failed" -ne 0 ]; then echo "provider host names are NOT blackholed in both address families"; return 1; fi
  echo "provider host names blackholed: IPv4 -> $SINK_V4, IPv6 -> $SINK_V6"
}

# --- Emulated resolver (self-test only) -------------------------------------------------------------
# Models glibc with "hosts: files dns" (the real resolver is exercised by --glibc-self-test): a
# family-specific lookup is answered from the hosts entries of that family, otherwise from DNS; an
# any-family lookup stops at the files source when it has an entry of either family; `getent hosts` asks
# for IPv6 first, then IPv4.
EMU_HOSTS="" EMU_DNS_A="" EMU_DNS_AAAA=""

emu_files() {
  printf '%s\n' "$EMU_HOSTS" | awk -v h="$2" -v fam="$1" \
    'NF > 1 { for (i = 2; i <= NF; i++) if ($i == h) { six = index($1, ":") > 0; if ((fam == 6) == six) print $1 } }'
}

emu_resolve() {
  local db=$1 h=$2 v4 v6 d4="" d6="" a="" x
  v4=$(emu_files 4 "$h"); v6=$(emu_files 6 "$h")
  [ -n "$v4" ] || d4=$EMU_DNS_A
  [ -n "$v6" ] || d6=$EMU_DNS_AAAA
  case $db in
    inet) a=${v4:-$d4} ;;
    inet6) a=${v6:-$d6} ;;
    any) if [ -n "$v4$v6" ]; then a="$v4 $v6"; else a="$EMU_DNS_A $EMU_DNS_AAAA"; fi ;;
    hosts) a=${v6:-$d6}; [ -n "$a" ] || a=${v4:-$d4} ;;
    *) return 2 ;;
  esac
  set -- $a
  [ $# -gt 0 ] || return 2
  for x; do printf '%s\n' "$x"; done
}

self_test() {
  local legacy v6only dual mixed none="" failures=0 total=0
  dual=$(entries)
  legacy=$(printf '%s %s' "$SINK_V4" "$PROVIDER_HOSTS")
  v6only=$(printf '%s %s' "$SINK_V6" "$PROVIDER_HOSTS")
  mixed=$(printf '%s\n192.0.2.10 %s' "$dual" "$PROVIDER_HOSTS")
  # The applied entries must cover both families for every host.
  printf '%s\n' "$dual" | grep -qxF "$SINK_V4 $PROVIDER_HOSTS" && printf '%s\n' "$dual" | grep -qxF "$SINK_V6 $PROVIDER_HOSTS" \
    || { echo "self-test FAIL: entries() does not cover both address families"; return 1; }

  # name | hosts entries | upstream DNS A | upstream DNS AAAA | expected verify result
  local A=192.0.2.10 AAAA=2001:db8::10
  while IFS='|' read -r name hosts dns_a dns_aaaa expect; do
    [ -n "$name" ] || continue
    total=$((total + 1))
    EMU_HOSTS=${!hosts}; EMU_DNS_A=${dns_a:+$A}; EMU_DNS_AAAA=${dns_aaaa:+$AAAA}
    local out got
    if out=$(RESOLVE=emu_resolve verify 2>&1); then got=pass; else got=fail; fi
    if [ "$got" = "$expect" ]; then
      printf 'ok   %-58s expected %-4s got %s\n' "$name" "$expect" "$got"
    else
      failures=$((failures + 1))
      printf 'FAIL %-58s expected %-4s got %s\n%s\n' "$name" "$expect" "$got" "$out"
    fi
  done <<'CASES'
dual-stack entries, upstream DNS IPv4-only|dual|a||pass
dual-stack entries, upstream DNS IPv6-only|dual||aaaa|pass
dual-stack entries, upstream DNS dual-stack|dual|a|aaaa|pass
dual-stack entries, no upstream DNS answer|dual|||pass
legacy IPv4-only entry, upstream DNS IPv6-only (IPv6 leak)|legacy||aaaa|fail
legacy IPv4-only entry, upstream DNS dual-stack (run 48491001365)|legacy|a|aaaa|fail
legacy IPv4-only entry, upstream DNS IPv4-only (IPv6 unverified)|legacy|a||fail
IPv6-only entry, upstream DNS IPv4-only (IPv4 leak)|v6only|a||fail
IPv6-only entry, upstream DNS dual-stack (IPv4 leak)|v6only|a|aaaa|fail
dual-stack entries plus a real IPv4 entry (mixed answer)|mixed|a|aaaa|fail
no entries, upstream DNS dual-stack|none|a|aaaa|fail
no entries, no upstream DNS answer (fail closed)|none|||fail
CASES
  echo "self-test: $((total - failures))/$total cases as expected"
  [ "$failures" -eq 0 ] && [ "$total" -eq 12 ]
}

glibc_self_test() {
  if [ "$(id -u)" != 0 ] || [ ! -f /.dockerenv ] || [ "${RAG_HOSTS_GLIBC_SELFTEST:-}" != 1 ]; then
    echo "refusing: --glibc-self-test rewrites /etc/hosts; run it only as root in a disposable --network none container with RAG_HOSTS_GLIBC_SELFTEST=1"
    return 2
  fi
  local orig failures=0 total=0 name lines expect got out
  orig=$(cat /etc/hosts)
  while IFS='|' read -r name lines expect; do
    [ -n "$name" ] || continue
    total=$((total + 1))
    { printf '%s\n' "$orig"; [ "$lines" = none ] || case $lines in
        dual) entries ;;
        legacy) printf '%s %s\n' "$SINK_V4" "$PROVIDER_HOSTS" ;;
        v6only) printf '%s %s\n' "$SINK_V6" "$PROVIDER_HOSTS" ;;
      esac; } > /etc/hosts
    if out=$(verify 2>&1); then got=pass; else got=fail; fi
    if [ "$got" = "$expect" ]; then printf 'ok   %-40s expected %-4s got %s\n' "$name" "$expect" "$got"
    else failures=$((failures + 1)); printf 'FAIL %-40s expected %-4s got %s\n' "$name" "$expect" "$got"; fi
    printf '%s\n' "$out" | sed -n '1p;/FAIL/p' | awk '!seen[$0]++' | sed 's/^/       /'
  done <<'CASES'
glibc: no entries (fail closed)|none|fail
glibc: legacy IPv4-only entry|legacy|fail
glibc: IPv6-only entry|v6only|fail
glibc: dual-stack entries (this script)|dual|pass
CASES
  printf '%s\n' "$orig" > /etc/hosts
  echo "glibc self-test: $((total - failures))/$total cases as expected"
  [ "$failures" -eq 0 ] && [ "$total" -eq 4 ]
}

case "${1:-}" in
  entries) entries ;;
  verify) verify ;;
  --self-test) self_test ;;
  --glibc-self-test) glibc_self_test ;;
  *) echo "usage: $0 entries|verify|--self-test|--glibc-self-test" >&2; exit 2 ;;
esac
