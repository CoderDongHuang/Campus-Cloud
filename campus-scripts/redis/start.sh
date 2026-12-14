#!/bin/sh
set -eu
escape_config() { printf '%s' "$1" | sed 's/\\/\\\\/g; s/"/\\"/g'; }
password=$(escape_config "$REDIS_PASSWORD")
if [ "$ROLE" = sentinel ]; then
  if [ ! -f /data/sentinel.conf ]; then
    cat > /data/sentinel.conf <<EOF
port $PORT
bind 0.0.0.0
protected-mode no
requirepass "$password"
sentinel resolve-hostnames yes
sentinel announce-hostnames yes
sentinel announce-port $PORT
sentinel monitor campus-master $REDIS_ANNOUNCE_IP 6380 2
sentinel auth-pass campus-master "$password"
sentinel down-after-milliseconds campus-master 5000
sentinel failover-timeout campus-master 30000
sentinel parallel-syncs campus-master 1
EOF
  fi
  exec redis-server /data/sentinel.conf --sentinel
fi
if [ ! -f /data/redis.conf ]; then
  cat > /data/redis.conf <<EOF
port $PORT
bind 0.0.0.0
protected-mode yes
requirepass "$password"
masterauth "$password"
appendonly yes
dir /data
replica-announce-ip $REDIS_ANNOUNCE_IP
replica-announce-port $PORT
EOF
  if [ "$PORT" != 6380 ]; then
    printf 'replicaof %s 6380\n' "$REDIS_ANNOUNCE_IP" >> /data/redis.conf
  fi
fi
exec redis-server /data/redis.conf
